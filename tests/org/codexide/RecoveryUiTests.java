package org.codexide;

import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.List;
import org.codexide.codex.event.ApprovalDecision;
import org.codexide.json.JSONObject;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.*;

/** Native SWT cancellation and recovery controls against an in-memory app-server. */
public final class RecoveryUiTests {
    private static void pump(Display display, java.util.function.BooleanSupplier done, String message) throws Exception {
        final long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(!done.getAsBoolean() && System.nanoTime()<deadline) {
            if(!display.readAndDispatch()) { Thread.sleep(5); }
        }
        RegressionTests.require(done.getAsBoolean(),message);
    }
    public static void main(String[] args) throws Exception {
        final Display display=new Display(); final Shell shell=new Shell(display); shell.setSize(700,400); shell.setLayout(new FillLayout());
        final List<RecoveryTests.Server> servers=new CopyOnWriteArrayList<>();
        final CodexUiSession session=new CodexUiSession(display,sink -> { final RecoveryTests.Server server=new RecoveryTests.Server(); servers.add(server); return server.client; });
        final AtomicReference<ApprovalPanel> panel=new AtomicReference<>();
        final AtomicBoolean promptShown=new AtomicBoolean(), promptDismissed=new AtomicBoolean(), ready=new AtomicBoolean(), restarted=new AtomicBoolean();
        final AtomicInteger accepted=new AtomicInteger(), rebinds=new AtomicInteger();
        try {
            final SubmissionStatusPanel delivery=new SubmissionStatusPanel(shell,()->{},()->{});
            delivery.refresh(OutgoingSubmission.State.SENDING,true);
            RegressionTests.require(!delivery.edit.getEnabled()&&!delivery.check.getEnabled(),"pending submission cannot be resent");
            delivery.refresh(OutgoingSubmission.State.UNKNOWN,false);
            RegressionTests.require(delivery.edit.getEnabled()&&!delivery.check.getEnabled(),"disconnected uncertain message stays editable but history is offline");
            delivery.refresh(OutgoingSubmission.State.UNKNOWN,true);
            RegressionTests.require(delivery.check.getEnabled(),"connected uncertain submission offers history check");
            RegressionTests.require(delivery.edit.getVisible() && delivery.check.getVisible(), "uncertain delivery keeps its recovery controls visible");
            delivery.refresh(OutgoingSubmission.State.ACCEPTED,true);
            RegressionTests.require(!delivery.edit.getEnabled(),"accepted task has no resend action");
            RegressionTests.require(!delivery.edit.getVisible() && !delivery.check.getVisible(), "accepted message uses a compact status without disabled recovery buttons");
            delivery.dispose(); shell.open();
            session.registerChat("thread1",new RecoveryTests.StubChat(){
                @Override public Shell approvalShell(){return shell;}
                @Override public void onSessionRestarted(){rebinds.incrementAndGet();}
                @Override public ChatPeer.ApprovalPrompt promptApproval(String title,String message){
                    display.syncExec(()->{ panel.set(new ApprovalPanel(shell,title,message)); shell.layout(true); promptShown.set(true); });
                    return new ChatPeer.ApprovalPrompt(){
                        public ApprovalDecision await(){
                            ApprovalDecision decision=panel.get().waitForDecision();
                            if(decision.isAccepted())accepted.incrementAndGet();
                            display.asyncExec(()->{if(!panel.get().isDisposed())panel.get().dispose(); promptDismissed.set(true);});
                            return decision;
                        }
                        public void resolveElsewhere(){panel.get().resolveElsewhere();}
                        public boolean isResolvedElsewhere(){return panel.get().isResolvedElsewhere();}
                    };
                }
            });
            session.connectAsync(error->{if(error!=null)throw new AssertionError(error);ready.set(true);});
            pump(display,ready::get,"fake app-server initialized for SWT test");
            servers.get(0).send(new JSONObject("{\"id\":77,\"method\":\"item/commandExecution/requestApproval\",\"params\":{\"threadId\":\"thread1\",\"turnId\":\"turn1\",\"itemId\":\"cmd1\",\"command\":\"echo test\"}}"));
            pump(display,promptShown::get,"native approval appears");
            session.restart(error->{if(error!=null)throw new AssertionError(error);restarted.set(true);});
            pump(display,()->restarted.get()&&promptDismissed.get()&&rebinds.get()==1,"restart removes pending approval and rebinds the open conversation");
            RegressionTests.require(accepted.get()==0,"old approval was never accepted or migrated");
            System.out.println("PASS: native delivery controls and reconnect while an approval is open");
        } finally { session.close(); for(RecoveryTests.Server server:servers)server.close(); shell.dispose(); display.dispose(); }
    }
}
