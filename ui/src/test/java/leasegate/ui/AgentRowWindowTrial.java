package leasegate.ui;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import javafx.application.Platform;

import leasegate.core.access.*;
import leasegate.core.win.PeerIdentity;
import leasegate.frame.InputOrigin;

import static leasegate.ui.GateWindowsTrial.*;
import static leasegate.ui.KeyProbe.*;

/// The approval window for a request from under an AI agent, as seen in real use (2026-12-10): this
/// process under powershell under cmd under claude.exe (which runs shells of its own) under cmd under a
/// terminal app. The agent's row is selectable and preselected, says what it covers, and a busy agent
/// (40 programs) is only shortened, never refused. Built but never shown.
/// java -cp <ui test classpath> leasegate.ui.AgentRowWindowTrial
public final class AgentRowWindowTrial {

    public static void main(String[] args) {
        Platform.startup(() -> {});
        Platform.setImplicitExit(false);
        TestInput.pretend(InputOrigin.DEVICE);
        var gate = MouseChoiceTrial.gate();
        for (var busy : new int[] { 0, 40 }) {
            var w = fx(() -> new ApprovalWindow<>(request(busy), gate, RULES, GIT, d -> {}));
            fx(() -> {
                w.build();
                var agent = w.table.rows.get(3);
                var tag = busy == 0 ? "agent with 6 programs" : "agent with 46 programs";
                check(tag + ": its row is an agent session, selectable", agent.category() == AnchorCategory.AGENT_SESSION && agent.selectable());
                check(tag + ": and preselected", w.table.selectedHop().orElse(-1) == 3);
                check(tag + ": breadth only shortens it (" + agent.cap().minutes() + " min, " + agent.cap().boundBy() + ")", agent.cap().minutes() >= DurationCaps.BREADTH_FLOOR);
                check(tag + ": the window says what it covers: " + w.coversLine.getText(), w.coversLine.getText().startsWith("claude.exe runs " + (6 + busy) + " programs now (")
                    && w.coversLine.getText().contains("cmd.exe") && w.coversLine.getText().endsWith("until it exits."));
                check(tag + ": the terminal app and the desktop above are still refused, by kind", w.table.rows.get(5).category() == AnchorCategory.TERMINAL_HOST && !w.table.rows.get(5).selectable() && !w.table.rows.get(6).selectable());
                w.withdraw();
                return null;
            });
        }
        System.out.println(failures == 0 ? "ALL OK" : failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }

    static final long PS = 900_200_002L, CMD = 900_200_003L, AGENT = 900_200_004L, OUTER = 900_200_005L, TABS = 900_200_006L, DESKTOP = 900_200_007L;

    /// `busy` more programs under the agent (node servers), besides its three shells and the command's chain.
    static Approval.Request<Items> request(int busy) {
        var me = PeerIdentity.resolve(ProcessHandle.current().pid());
        var now = Instant.now();
        var kids = new java.util.HashMap<Long, List<Long>>();
        var paths = new java.util.HashMap<Long, String>();
        var agentKids = new java.util.ArrayList<>(List.of(CMD, 900_200_011L, 900_200_012L, 900_200_013L));
        for (var i = 0; i < busy; i++) { agentKids.add(900_210_000L + i); paths.put(900_210_000L + i, "C:\\Apps\\node\\node.exe"); }
        kids.putAll(Map.of(AGENT, agentKids, CMD, List.of(PS), PS, List.of(me.pid()), OUTER, List.of(AGENT), TABS, List.of(OUTER), DESKTOP, List.of(TABS)));
        paths.putAll(Map.of(CMD, "C:\\Windows\\System32\\cmd.exe", 900_200_011L, "C:\\Windows\\System32\\cmd.exe",
            900_200_012L, "C:\\Windows\\System32\\WindowsPowerShell\\v1.0\\powershell.exe", 900_200_013L, "C:\\Git\\usr\\bin\\bash.exe",
            PS, "C:\\Windows\\System32\\WindowsPowerShell\\v1.0\\powershell.exe", me.pid(), "C:\\Apps\\tool\\tool.exe"));
        var tree = ProcessTree.of(kids, paths);
        var chain = List.of(
            new AncestryNode(me.pid(), me.imagePath(), me.startInstant(), 0),
            new AncestryNode(PS, "C:\\Windows\\System32\\WindowsPowerShell\\v1.0\\powershell.exe", Optional.of(now.minusSeconds(1)), 1),
            new AncestryNode(CMD, "C:\\Windows\\System32\\cmd.exe", Optional.of(now.minusSeconds(2)), 2),
            new AncestryNode(AGENT, "C:\\Users\\someone\\.local\\bin\\claude.exe", Optional.of(now.minus(Duration.ofMinutes(40))), 6 + busy),
            new AncestryNode(OUTER, "C:\\Windows\\System32\\cmd.exe", Optional.of(now.minus(Duration.ofHours(2))), 7 + busy),
            new AncestryNode(TABS, "C:\\Apps\\Tabs\\Tabs.exe", Optional.of(now.minus(Duration.ofHours(5))), 20 + busy),
            new AncestryNode(DESKTOP, "C:\\Windows\\explorer.exe", Optional.of(now.minus(Duration.ofDays(1))), 60 + busy));
        return new Approval.Request<>(Approval.Kind.ATTESTED, me, chain, tree, new Items(Set.of("example-org/example-repo"), null), "git", null, null);
    }
}
