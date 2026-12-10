package leasegate.core.trial;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import leasegate.core.access.*;

import static leasegate.core.access.AnchorCategory.*;
import static leasegate.core.trial.Checks.check;

/// PRP 0018: a gate can let a request run longer under a long-lived anchor than the hop and
/// descendant caps alone allow, by the anchor's category (`LeaseRules.capByScope(base, scope,
/// category)`), and the window's suggested anchor follows the same caps. A gate that overrides only
/// the older two-argument hook keeps working; the desktop and a terminal host stay at zero whatever
/// a gate says; a gate can ask the passphrase only for long approvals (`needsPassphrase(scope, minutes)`).
/// java -cp <core classes and test-classes> leasegate.core.trial.CapsByCategoryTrial
public final class CapsByCategoryTrial {

    /// An agent session earns eight hours for a narrow request; anything else is left as it is.
    static final LeaseRules<TestScope> AGENT_LONGER = new Rules() {
        @Override public DurationCaps.Result capByScope(DurationCaps.Result base, TestScope s, AnchorCategory c) {
            return c == AGENT_SESSION && !s.unscoped() ? new DurationCaps.Result(480, "the gate, for an agent session") : base;
        }
    };

    /// Tries to make the desktop and a terminal an anchor, and to return a negative cap for a shell.
    static final LeaseRules<TestScope> GREEDY = new Rules() {
        @Override public DurationCaps.Result capByScope(DurationCaps.Result base, TestScope s, AnchorCategory c) {
            return c == SHELL_OR_TAB ? new DurationCaps.Result(-5, "negative") : new DurationCaps.Result(1440, "greedy");
        }
    };

    /// Only the older hook: halves every cap.
    static final LeaseRules<TestScope> OLD_HOOK = new Rules() {
        @Override public DurationCaps.Result capByScope(DurationCaps.Result base, TestScope s) {
            return new DurationCaps.Result(base.minutes() / 2, "half");
        }
    };

    /// The passphrase only for more than two hours.
    static final LeaseRules<TestScope> LONG_NEEDS_PASS = new Rules() {
        @Override public boolean needsPassphrase(TestScope s, int minutes) { return minutes > 120; }
    };

    public static void main(String[] args) {
        var narrow = TestScope.of("one");
        var structural = DurationCaps.compute(AGENT_SESSION, 1, 12);
        check("the structural cap of an agent session busy with 12 processes is 30 minutes (live descendants)", structural.minutes() == 30);
        check("a gate without the hook gets the structural caps", DurationCaps.compute(AGENT_SESSION, 1, 12, narrow, TestScope.RULES).equals(structural));
        check("a gate that overrides only the older hook still has it applied",
            DurationCaps.compute(ORDINARY_PROCESS, 1, 0, narrow, OLD_HOOK).minutes() == 720);
        var raised = DurationCaps.compute(AGENT_SESSION, 1, 12, narrow, AGENT_LONGER);
        check("the category hook lets the gate raise an agent session to 8 hours", raised.minutes() == 480 && raised.boundBy().contains("agent"));
        check("... for a narrow request only, as the gate decided", DurationCaps.compute(AGENT_SESSION, 1, 12, TestScope.ALL, AGENT_LONGER).minutes() == 30);
        check("... and not for a shell", DurationCaps.compute(SHELL_OR_TAB, 1, 0, narrow, AGENT_LONGER).minutes() == 30);
        check("the desktop stays at zero whatever the gate returns", DurationCaps.compute(SESSION_ROOT, 3, 40, narrow, GREEDY).minutes() == 0);
        check("a terminal host stays at zero whatever the gate returns", DurationCaps.compute(TERMINAL_HOST, 2, 10, narrow, GREEDY).minutes() == 0);
        check("a negative cap from a gate counts as zero", DurationCaps.compute(SHELL_OR_TAB, 1, 0, narrow, GREEDY).minutes() == 0);

        check("needsPassphrase(scope, minutes) defaults to needsPassphrase(scope)",
            TestScope.RULES.needsPassphrase(TestScope.ALL, 15) && !TestScope.RULES.needsPassphrase(narrow, 1440));
        check("a gate can ask the passphrase only for long approvals",
            !LONG_NEEDS_PASS.needsPassphrase(narrow, 120) && LONG_NEEDS_PASS.needsPassphrase(narrow, 240));

        suggestion(narrow);
        System.exit(Checks.summary());
    }

    /// An agent session busy with 34 processes. Until 0.5 its live descendants capped it at zero and the
    /// suggestion passed over it; since 0.5.1 breadth only shortens (to 30 minutes at the least), so the
    /// agent is suggested with the structural caps too, and a gate that lets agents run longer gets it as well.
    static void suggestion(TestScope narrow) {
        var tree = new ProcessTree();
        var now = Instant.now();
        var chain = List.of(
            node(900_000_101L, "C:\\tools\\client.exe", now, 0),
            node(900_000_102L, "C:\\Git\\usr\\bin\\bash.exe", now.minusSeconds(1), 1),
            node(900_000_103L, "C:\\Users\\someone\\.local\\bin\\claude.exe", now.minus(Duration.ofMinutes(40)), 34),
            node(900_000_104L, "C:\\Windows\\System32\\cmd.exe", now.minus(Duration.ofHours(3)), 35),
            node(900_000_105L, "C:\\Windows\\explorer.exe", now.minus(Duration.ofDays(2)), 80));
        check("structural caps: the busy agent session (34 processes) is suggested all the same, breadth only shortening it",
            AnchorSuggestion.suggest(chain, tree) == 2 && DurationCaps.compute(AGENT_SESSION, 1, 34).minutes() == DurationCaps.BREADTH_FLOOR);
        check("breadth never refuses: 1000 processes under an ordinary program or a shell still earn the floor",
            DurationCaps.compute(ORDINARY_PROCESS, 1, 1000).minutes() == 30 && DurationCaps.compute(SHELL_OR_TAB, 1, 1000).minutes() == 30
                && DurationCaps.compute(AGENT_SESSION, 1, 1000).boundBy().contains("1000 processes"));
        check("what is refused is refused by kind: the desktop and a terminal host, however few they cover",
            DurationCaps.compute(SESSION_ROOT, 1, 0).minutes() == 0 && DurationCaps.compute(TERMINAL_HOST, 1, 1).minutes() == 0);
        check("the gate's caps: the agent session it lets run longer is suggested",
            AnchorSuggestion.suggest(chain, tree, narrow, AGENT_LONGER) == 2);
        check("a gate with no hook suggests what the structural caps suggest",
            AnchorSuggestion.suggest(chain, tree, narrow, TestScope.RULES) == AnchorSuggestion.suggest(chain, tree));
    }

    static AncestryNode node(long pid, String path, Instant started, int descendants) {
        return new AncestryNode(pid, path, Optional.of(started), descendants);
    }

    /// TestScope's rules, open for the overrides above.
    static class Rules implements LeaseRules<TestScope> {
        @Override public String product() { return TestScope.RULES.product(); }
        @Override public int keyedMaxMinutes(TestScope s) { return TestScope.RULES.keyedMaxMinutes(s); }
        @Override public List<ScopeLine> describe(TestScope s) { return TestScope.RULES.describe(s); }
        @Override public ScopeLine summary(TestScope s) { return TestScope.RULES.summary(s); }
        @Override public void writeScope(ObjectNode into, TestScope s) { TestScope.RULES.writeScope(into, s); }
        @Override public TestScope readScope(JsonNode from) { return TestScope.RULES.readScope(from); }
        @Override public TestScope stored(TestScope s) { return TestScope.RULES.stored(s); }
    }
}
