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
