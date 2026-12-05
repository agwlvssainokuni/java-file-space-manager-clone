package cherry.filespace;

import cherry.filespace.config.FileSpacesConfig;
import cherry.filespace.config.TransferAction;
import cherry.filespace.config.TransferRule;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class TransferPolicy {
    private final Map<Key, Set<TransferAction>> rules;

    private TransferPolicy(Map<Key, Set<TransferAction>> rules) {
        this.rules = Map.copyOf(rules);
    }

    public static TransferPolicy from(FileSpacesConfig config) {
        Objects.requireNonNull(config, "config");
        Map<Key, Set<TransferAction>> mutable = new HashMap<>();
        for (TransferRule rule : config.transfers()) {
            mutable.computeIfAbsent(new Key(rule.from(), rule.to()), ignored -> new HashSet<>())
                    .addAll(rule.actions());
        }
        Map<Key, Set<TransferAction>> immutable = new HashMap<>();
        mutable.forEach((key, actions) -> immutable.put(key, Set.copyOf(actions)));
        return new TransferPolicy(immutable);
    }

    public boolean allows(String fromId, String toId, TransferAction action) {
        Objects.requireNonNull(action, "action");
        return rules.getOrDefault(new Key(fromId, toId), Set.of()).contains(action);
    }

    public boolean hasAnyRule(String a, String b) {
        return rules.containsKey(new Key(a, b)) || rules.containsKey(new Key(b, a));
    }

    private record Key(String from, String to) {}
}
