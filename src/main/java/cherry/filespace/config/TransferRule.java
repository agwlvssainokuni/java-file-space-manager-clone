package cherry.filespace.config;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

public record TransferRule(String from, String to, Set<TransferAction> actions) {
    public TransferRule {
        if (from == null || from.isEmpty() || to == null || to.isEmpty()
                || actions == null || actions.isEmpty() || actions.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Invalid transfer rule");
        }
        actions = Set.copyOf(actions);
    }

    public static TransferRule of(String from, String to, TransferAction... actions) {
        if (actions == null) {
            throw new IllegalArgumentException("actions is null");
        }
        return new TransferRule(from, to, new HashSet<>(Arrays.asList(actions)));
    }
}
