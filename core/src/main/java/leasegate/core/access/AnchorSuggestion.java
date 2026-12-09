package leasegate.core.access;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.ToIntBiFunction;

/// Which ancestor the approval window selects first. Prefer the agent session the request comes
/// from: an agent outlives every command it runs, so an approval anchored there also covers the
/// next command, while the shell an agent wraps each command in dies with that command. Without an
/// agent in the chain, the design doc's principle applies: "prefer the shallowest ancestor that is
/// materially longer-lived than the client, and never suggest at or above the terminal host."
/// Either way only a hop whose cap is above zero is suggested. Shared by ConsoleApproval and the
/// JavaFX approval window so the two never drift apart.
public final class AnchorSuggestion {

    /// Returns the suggested hop index, or -1 if there is no agent and nothing above the client
    /// looks materially longer-lived (the human then has to pick by hand). Judges each hop by the
    /// three structural caps only; a gate with caps of its own uses the overload with its rules.
    public static int suggest(List<AncestryNode> chain, ProcessTree tree) {
        return suggest(chain, tree, (hop, category) ->
            DurationCaps.compute(category, Hops.effective(chain, hop), chain.get(hop).descendantCount()).minutes());
    }

    /// The same choice, judged by the caps the approval window shows for this request: the
    /// structural ones and the gate's own (`LeaseRules.capByScope`). An agent session that the gate
    /// lets run longer than its live descendants alone would is then suggested, as the window offers it.
    public static <S extends Scope<S>> int suggest(List<AncestryNode> chain, ProcessTree tree, S scope, LeaseRules<S> rules) {
        return suggest(chain, tree, (hop, category) ->
            DurationCaps.compute(category, Hops.effective(chain, hop), chain.get(hop).descendantCount(), scope, rules).minutes());
    }

    static int suggest(List<AncestryNode> chain, ProcessTree tree, ToIntBiFunction<Integer, AnchorCategory> capAt) {
        var categories = new AnchorCategory[chain.size()];
        for (var hop = 1; hop < chain.size(); hop++) categories[hop] = CategoryClassifier.classify(chain.get(hop), hop, chain.size(), tree);
        for (var hop = 1; hop < chain.size(); hop++)
            if (categories[hop] == AnchorCategory.AGENT_SESSION && capAt.applyAsInt(hop, categories[hop]) > 0) return hop;
        for (var hop = 1; hop < chain.size(); hop++)
            if (capAt.applyAsInt(hop, categories[hop]) > 0 && materiallyLongerLived(chain.get(0), chain.get(hop))) return hop;
        return -1;
    }

    static boolean materiallyLongerLived(AncestryNode client, AncestryNode candidate) {
        return ageSeconds(candidate) > ageSeconds(client) + 5;
    }

    static long ageSeconds(AncestryNode node) {
        return node.startInstant().map(s -> Duration.between(s, Instant.now()).toSeconds()).orElse(0L);
    }

    private AnchorSuggestion() {}
}
