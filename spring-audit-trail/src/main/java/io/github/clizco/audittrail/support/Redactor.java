package io.github.clizco.audittrail.support;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * Decides which keys are sensitive. Matching is case-insensitive and partial:
 * {@code password} also matches {@code user_password}.
 */
public final class Redactor {

    /** Same defaults as the express-audit-trail npm package. */
    public static final List<String> DEFAULTS = List.of("password", "passwd", "token", "accessToken",
            "refreshToken", "secret", "authorization", "apiKey");

    private final List<String> needles;

    public Redactor(Collection<String> extra) {
        List<String> all = new ArrayList<>(DEFAULTS);
        if (extra != null) {
            all.addAll(extra);
        }
        this.needles = all.stream().map(Redactor::normalize).toList();
    }

    public boolean isRedacted(String key) {
        String normalized = normalize(key);
        return needles.stream().anyMatch(normalized::contains);
    }

    /** Lower case without separators, so {@code api_key}, {@code API-KEY} and {@code apiKey} all match. */
    private static String normalize(String key) {
        return key.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
    }
}
