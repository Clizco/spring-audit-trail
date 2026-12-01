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
        this.needles = all.stream().map(key -> key.toLowerCase(Locale.ROOT)).toList();
    }

    public boolean isRedacted(String key) {
        String lower = key.toLowerCase(Locale.ROOT);
        return needles.stream().anyMatch(lower::contains);
    }
}
