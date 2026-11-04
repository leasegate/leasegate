package leasegate.core.trial;

import leasegate.core.access.ProcessTree;

import java.util.*;

/// PRP 32: ProcessTree.snapshot() took about 5 s on a Windows machine with ~340 processes, on every
/// lease call, because ProcessHandle.parent() costs ~25 ms per process there. This trial times
/// what an approval check does (snapshot + decorate the caller's chain) five times and asserts the
/// median is far under that, then checks the descendant counts against the JDK's own answer.
/// Run on a machine with its normal process load; a quiet one hides the defect.
public class ProcessTreeSnapshotTrial {

    static final long BOUND_MS = 500;

    public static void main(String[] args) {
        var self = ProcessHandle.current().pid();
        var ms = new long[5];
        List<leasegate.core.access.AncestryNode> chain = null;
        for (var i = 0; i < ms.length; i++) {
            var t0 = System.nanoTime();
            var raw = ProcessTree.rawChain(self);
            var tree = ProcessTree.snapshot();
            chain = tree.decorate(raw);
            ms[i] = (System.nanoTime() - t0) / 1_000_000;
        }
        var sorted = ms.clone();
        Arrays.sort(sorted);
        var median = sorted[sorted.length / 2];
        var procs = ProcessHandle.allProcesses().count();
        System.out.println("processes=" + procs + " chain=" + chain.size() + " runs(ms)=" + Arrays.toString(ms) + " median=" + median + "ms bound=" + BOUND_MS + "ms");

        var failed = 0;
        if (median >= BOUND_MS) { System.out.println("FAIL: median " + median + "ms is not under " + BOUND_MS + "ms"); failed++; }

        // Correctness: the counts must match what the JDK itself reports (a process may start or
        // end between the two readings, so a difference of a couple is not a defect).
        for (var node : chain) {
            var ref = ProcessHandle.of(node.pid()).map(h -> (int) h.descendants().count()).orElse(0);
            var d = Math.abs(ref - node.descendantCount());
            System.out.println("  pid " + node.pid() + " " + node.imageName() + " descendants: snapshot=" + node.descendantCount() + " jdk=" + ref);
            if (d > 2) { System.out.println("FAIL: counts differ by " + d); failed++; }
        }
        // The caller itself has no live descendants beyond what this trial started: none.
        var names = ProcessTree.snapshot().childImageNames(chain.get(chain.size() > 1 ? 1 : 0).pid());
        System.out.println("  children of the parent: " + names);
        if (chain.size() > 1 && names.stream().noneMatch(n -> n.startsWith("java"))) { System.out.println("FAIL: childImageNames of the parent does not list this java process"); failed++; }

        System.out.println(failed == 0 ? "ALL OK" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
