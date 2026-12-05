/*
 * Copyright 2026 agwlvssainokuni
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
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
        Objects.requireNonNull(fromId, "fromId");
        Objects.requireNonNull(toId, "toId");
        Objects.requireNonNull(action, "action");
        return rules.getOrDefault(new Key(fromId, toId), Set.of()).contains(action);
    }

    public boolean hasAnyRule(String a, String b) {
        Objects.requireNonNull(a, "a");
        Objects.requireNonNull(b, "b");
        return rules.containsKey(new Key(a, b)) || rules.containsKey(new Key(b, a));
    }

    private record Key(String from, String to) {}
}
