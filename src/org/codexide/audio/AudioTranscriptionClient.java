package org.codexide.audio;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

import org.codexide.json.JSONObject;

/** HTTP clients for OpenAI Audio Transcriptions and whisper.cpp's server endpoint. */
public final class AudioTranscriptionClient {

    private static final URI OPENAI_TRANSCRIPTIONS_URI =
            URI.create("https://api.openai.com/v1/audio/transcriptions");
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(90L);

    private final HttpClient httpClient;

    public AudioTranscriptionClient() {
        httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15L)).build();
    }

    public String transcribe(final byte[] wav, final AudioTranscriptionSettings settings)
            throws IOException, InterruptedException {
        if (wav == null || wav.length == 0) {
            throw new IOException("The microphone recording is empty.");
        }
        if (settings == null || !settings.isConfigured()) {
            throw new IOException("Audio transcription is not configured in Eclipse preferences.");
        }
        if (settings.provider() == AudioTranscriptionSettings.Provider.WHISPER_CPP) {
            return transcribeWithWhisperCpp(wav, settings.whisperCppUrl());
        }
        return transcribeWithOpenAi(wav, settings.openAiModel(), settings.openAiApiKey());
    }

    private String transcribeWithOpenAi(final byte[] wav, final String model, final String apiKey)
            throws IOException, InterruptedException {
        final MultipartBody multipart = new MultipartBody();
        multipart.addText("model", model);
        multipart.addFile("file", "recording.wav", "audio/wav", wav);
        final HttpRequest request = HttpRequest.newBuilder(OPENAI_TRANSCRIPTIONS_URI)
                .timeout(REQUEST_TIMEOUT)
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", multipart.contentType())
                .POST(HttpRequest.BodyPublishers.ofByteArray(multipart.bytes()))
                .build();
        return sendForTranscript(request, "OpenAI");
    }

    private String transcribeWithWhisperCpp(final byte[] wav, final String configuredUrl)
            throws IOException, InterruptedException {
        final URI uri = normalizeWhisperCppUri(configuredUrl);
        final MultipartBody multipart = new MultipartBody();
        multipart.addText("response_format", "json");
        if (uri.getPath() != null && uri.getPath().endsWith("/v1/audio/transcriptions")) {
            multipart.addText("model", "whisper-1");
        }
        multipart.addFile("file", "recording.wav", "audio/wav", wav);
        final HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", multipart.contentType())
                .POST(HttpRequest.BodyPublishers.ofByteArray(multipart.bytes()))
                .build();
        return sendForTranscript(request, "Whisper.cpp");
    }

    private String sendForTranscript(final HttpRequest request, final String provider)
            throws IOException, InterruptedException {
        final HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        final int status = response.statusCode();
        final String body = response.body() == null ? "" : response.body().trim();
        if (status < 200 || status >= 300) {
            throw new IOException(provider + " transcription failed (HTTP " + status + "): "
                    + concise(body));
        }
        final String transcript = transcriptText(body);
        if (transcript == null || transcript.trim().isEmpty()) {
            throw new IOException(provider + " returned an empty transcription.");
        }
        return transcript.trim();
    }

    private static String transcriptText(final String body) {
        if (body == null || body.isEmpty()) {
            return null;
        }
        if (body.charAt(0) != '{') {
            return body;
        }
        try {
            return new JSONObject(body).optString("text", null);
        } catch (final RuntimeException ex) {
            return body;
        }
    }

    private static URI normalizeWhisperCppUri(final String configuredUrl) throws IOException {
        try {
            final URI configured = URI.create(configuredUrl.trim());
            final String scheme = configured.getScheme();
            if (!("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))) {
                throw new IOException("Whisper.cpp URL must use HTTP or HTTPS.");
            }
            final String path = configured.getPath();
            if (path == null || path.isEmpty() || "/".equals(path)) {
                final String base = configured.toString().endsWith("/")
                        ? configured.toString().substring(0, configured.toString().length() - 1)
                        : configured.toString();
                return URI.create(base + "/inference");
            }
            return configured;
        } catch (final IllegalArgumentException ex) {
            throw new IOException("Invalid Whisper.cpp server URL.", ex);
        }
    }

    private static String concise(final String body) {
        if (body == null || body.isEmpty()) {
            return "no response body";
        }
        return body.length() <= 400 ? body : body.substring(0, 400) + "...";
    }

    /** In-memory multipart body; push-to-talk recordings are deliberately bounded in duration. */
    private static final class MultipartBody {

        private final String boundary = "codexide-" + UUID.randomUUID().toString();
        private final ByteArrayOutputStream output = new ByteArrayOutputStream();
        private boolean finished;

        void addText(final String name, final String value) throws IOException {
            startPart("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n");
            write(value == null ? "" : value);
            write("\r\n");
        }

        void addFile(final String name, final String fileName, final String contentType,
                     final byte[] bytes) throws IOException {
            startPart("Content-Disposition: form-data; name=\"" + name + "\"; filename=\""
                    + fileName + "\"\r\nContent-Type: " + contentType + "\r\n\r\n");
            output.write(bytes);
            write("\r\n");
        }

        String contentType() {
            return "multipart/form-data; boundary=" + boundary;
        }

        byte[] bytes() throws IOException {
            if (!finished) {
                write("--" + boundary + "--\r\n");
                finished = true;
            }
            return output.toByteArray();
        }

        private void startPart(final String headers) throws IOException {
            if (finished) {
                throw new IOException("Multipart body is already complete.");
            }
            write("--" + boundary + "\r\n");
            write(headers);
        }

        private void write(final String value) throws IOException {
            output.write(value.getBytes(StandardCharsets.UTF_8));
        }
    }
}
