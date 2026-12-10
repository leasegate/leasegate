package leasegate.core.trial;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import leasegate.core.access.*;

import static leasegate.core.trial.Checks.check;

/// The chain seen in real use (2026-12-10): a CLI under powershell under cmd under claude.exe (an AI agent,
/// which runs each command in a shell of its own, so most of its children are shells) under cmd under a
/// terminal app. The agent was classed a terminal host for those shell children, greyed out, and the
/// suggestion went above it. Now a known agent is an agent session first: selectable, and suggested. Also
/// the name Claude Code's running program takes while it updates itself (`claude.exe.old.<time>.<pid>`).
/// java -cp <core classes and test-classes> leasegate.core.trial.AgentRowTrial
public final class AgentRowTrial {

    static final long CLIENT = 900_100_001L, PS = 900_100_002L, CMD = 900_100_003L, AGENT = 900_100_004L,
        OUTER = 900_100_005L, TABS = 900_100_006L, DESKTOP = 900_100_007L;

    public static void main(String[] args) {
        var tree = tree();
        var chain = chain("C:\\Users\\someone\\.local\\bin\\claude.exe");
        check("the agent with four shell children is an agent session, not a terminal host",
            CategoryClassifier.classify(chain.get(3), 3, chain.size(), tree) == AnchorCategory.AGENT_SESSION);
        check("a program that is not an agent, with the same shell children, is still a terminal host",
            CategoryClassifier.classify(new AncestryNode(AGENT, "C:\\Apps\\Host\\host.exe", Optional.of(Instant.now()), 7), 3, chain.size(), tree) == AnchorCategory.TERMINAL_HOST);
        check("the shells and the terminal app keep their categories",
            CategoryClassifier.classify(chain.get(1), 1, chain.size(), tree) == AnchorCategory.SHELL_OR_TAB
                && CategoryClassifier.classify(chain.get(4), 4, chain.size(), tree) == AnchorCategory.SHELL_OR_TAB
                && CategoryClassifier.classify(chain.get(6), 6, chain.size(), tree) == AnchorCategory.SESSION_ROOT);
        check("the terminal app (Tabs) is a terminal host by its name, refused however few tabs it has open",
            CategoryClassifier.classify(chain.get(5), 5, chain.size(), tree) == AnchorCategory.TERMINAL_HOST);
        var cap = DurationCaps.compute(AnchorCategory.AGENT_SESSION, Hops.effective(chain, 3), chain.get(3).descendantCount());
        check("the agent's row earns a duration, so it can be chosen (" + cap.minutes() + " min, " + cap.boundBy() + ")", cap.minutes() > 0);
        check("the suggestion is the agent's row, not a row above it", AnchorSuggestion.suggest(chain, tree) == 3);
        check("also judged by a gate's own caps", AnchorSuggestion.suggest(chain, tree, TestScope.of("a"), TestScope.RULES) == 3);

        var renamed = chain("C:\\Users\\someone\\.local\\bin\\claude.exe.old.1765398123456.4242");
        check("claude.exe.old.<time>.<pid> (Claude Code updating itself) is the same agent", KnownPrograms.isAgent(renamed.get(3))
            && CategoryClassifier.classify(renamed.get(3), 3, renamed.size(), tree) == AnchorCategory.AGENT_SESSION
            && AnchorSuggestion.suggest(renamed, tree) == 3);
        check("a program merely starting with claude is not", !KnownPrograms.isAgent(new AncestryNode(1, "C:\\x\\claude-helper.exe", Optional.empty(), 0)));
        System.exit(Checks.summary());
    }

    /// The agent runs three shells of its own beside the cmd that leads to the client.
    static ProcessTree tree() {
        return ProcessTree.of(Map.of(
                AGENT, List.of(CMD, 900_100_011L, 900_100_012L, 900_100_013L),
                CMD, List.of(PS), PS, List.of(CLIENT), OUTER, List.of(AGENT), TABS, List.of(OUTER), DESKTOP, List.of(TABS)),
            Map.of(CMD, "C:\\Windows\\System32\\cmd.exe", 900_100_011L, "C:\\Windows\\System32\\cmd.exe",
                900_100_012L, "C:\\Windows\\System32\\WindowsPowerShell\\v1.0\\powershell.exe", 900_100_013L, "C:\\Git\\usr\\bin\\bash.exe",
                PS, "C:\\Windows\\System32\\WindowsPowerShell\\v1.0\\powershell.exe", CLIENT, "C:\\Apps\\tool\\tool.exe",
                AGENT, "C:\\Users\\someone\\.local\\bin\\claude.exe", OUTER, "C:\\Windows\\System32\\cmd.exe", TABS, "C:\\Apps\\Tabs\\Tabs.exe"));
    }

    static List<AncestryNode> chain(String agentPath) {
        var now = Instant.now();
        return List.of(
            new AncestryNode(CLIENT, "C:\\Apps\\tool\\tool.exe", Optional.of(now), 0),
            new AncestryNode(PS, "C:\\Windows\\System32\\WindowsPowerShell\\v1.0\\powershell.exe", Optional.of(now.minusSeconds(1)), 1),
            new AncestryNode(CMD, "C:\\Windows\\System32\\cmd.exe", Optional.of(now.minusSeconds(2)), 2),
            new AncestryNode(AGENT, agentPath, Optional.of(now.minus(Duration.ofMinutes(40))), 7),
            new AncestryNode(OUTER, "C:\\Windows\\System32\\cmd.exe", Optional.of(now.minus(Duration.ofHours(2))), 8),
            new AncestryNode(TABS, "C:\\Apps\\Tabs\\Tabs.exe", Optional.of(now.minus(Duration.ofHours(5))), 20),
            new AncestryNode(DESKTOP, "C:\\Windows\\explorer.exe", Optional.of(now.minus(Duration.ofDays(1))), 60));
    }
}
