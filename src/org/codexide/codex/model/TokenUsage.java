package org.codexide.codex.model;

import org.codexide.json.JSONObject;

/**
 * Account-wide token usage summary returned by {@code account/usage/read}.
 * Captures lifetime tokens, daily peak, and streak information.
 */
public final class TokenUsage {

    private final Long lifetimeTokens;
    private final Long peakDailyTokens;
    private final Long currentStreakDays;
    private final Long longestStreakDays;
    private final Long longestRunningTurnSec;

    private TokenUsage(final Long lifetimeTokens,
                       final Long peakDailyTokens,
                       final Long currentStreakDays,
                       final Long longestStreakDays,
                       final Long longestRunningTurnSec) {
        this.lifetimeTokens = lifetimeTokens;
        this.peakDailyTokens = peakDailyTokens;
        this.currentStreakDays = currentStreakDays;
        this.longestStreakDays = longestStreakDays;
        this.longestRunningTurnSec = longestRunningTurnSec;
    }

    public static TokenUsage fromJson(final JSONObject summary) {
        if (summary == null) {
            return null;
        }
        return new TokenUsage(
                JsonSupport.optLongOrNull(summary, "lifetimeTokens"),
                JsonSupport.optLongOrNull(summary, "peakDailyTokens"),
                JsonSupport.optLongOrNull(summary, "currentStreakDays"),
                JsonSupport.optLongOrNull(summary, "longestStreakDays"),
                JsonSupport.optLongOrNull(summary, "longestRunningTurnSec")
        );
    }

    public Long lifetimeTokens() {
        return lifetimeTokens;
    }

    public Long peakDailyTokens() {
        return peakDailyTokens;
    }

    public Long currentStreakDays() {
        return currentStreakDays;
    }

    public Long longestStreakDays() {
        return longestStreakDays;
    }

    public Long longestRunningTurnSec() {
        return longestRunningTurnSec;
    }
}
