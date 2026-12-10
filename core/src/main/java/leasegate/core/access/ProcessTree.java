package leasegate.core.access;

import java.util.*;

/// A snapshot of every visible process on the machine, from which an ancestry chain and live
/// descendant counts can be read -- the same shape ProcTree.java proved works. The count is
/// knowingly a snapshot (the design doc accepts this: a terminal that grows from one tab to forty
/// while a grant is live is a known, accepted looseness -- the anchor still dies when it closes).
public final class ProcessTree {

    /// parent pid -> child pids.
    final Map<Long, List<Long>> kids = new HashMap<>();
    /// pid -> image path, for a tree described by hand (`of`); a snapshot asks the live process instead.
    final Map<Long, String> paths = new HashMap<>();

    /// A tree described by hand: each parent pid with its children, and the image paths of those
    /// children. For trials, and for a gate that learns its processes some other way.
    public static ProcessTree of(Map<Long, List<Long>> children, Map<Long, String> imagePaths) {
        var tree = new ProcessTree();
        tree.kids.putAll(children);
        tree.paths.putAll(imagePaths);
        return tree;
    }

    /// On Windows ONE Toolhelp32 snapshot gives every parent pid at once. The portable route below
    /// asks ProcessHandle.parent() of each process, which on Windows takes a snapshot of its own per
    /// call, about 25 ms each: 5 to 8 seconds with ~340 processes, paid on every lease call (PRP 32).
    /// Never call parent() in a loop over all processes on a request path.
    public static ProcessTree snapshot() {
        var tree = new ProcessTree();
        var fast = WinProcessTable.childrenByParent();
        if (fast.isPresent()) { tree.kids.putAll(fast.get()); return tree; }
        for (var p : ProcessHandle.allProcesses().toList())
            p.parent().ifPresent(par -> tree.kids.computeIfAbsent(par.pid(), k -> new ArrayList<>()).add(p.pid()));
        return tree;
    }

    public int descendantCount(long pid) {
        var n = 0;
        var seen = new HashSet<Long>(); // a reused pid can make a loop in a snapshot; never walk one twice
        seen.add(pid);
        var stack = new ArrayDeque<Long>();
        stack.push(pid);
        while (!stack.isEmpty())
            for (var c : kids.getOrDefault(stack.pop(), List.of())) if (seen.add(c)) { n++; stack.push(c); }
        return n;
    }

    public List<String> childImageNames(long pid) {
        return kids.getOrDefault(pid, List.of()).stream().map(this::imageName).toList();
    }

    /// The image names (lower-cased file names) of the live descendants of `pid`, nearest first, at most
    /// `limit` of them: what an approval anchored there covers now. Empty names (a process that ended) are left out.
    public List<String> descendantImageNames(long pid, int limit) {
        var out = new ArrayList<String>();
        var seen = new HashSet<Long>();
        seen.add(pid);
        var queue = new ArrayDeque<Long>();
        queue.add(pid);
        while (!queue.isEmpty() && out.size() < limit)
            for (var c : kids.getOrDefault(queue.poll(), List.of()))
                if (seen.add(c) && out.size() < limit) {
                    queue.add(c);
                    var name = imageName(c);
                    if (!name.isEmpty()) out.add(name);
                }
        return out;
    }

    String imageName(long pid) {
        var c = paths.containsKey(pid) ? paths.get(pid).toLowerCase() : ProcessHandle.of(pid).map(h -> h.info().command().orElse("")).orElse("").toLowerCase();
        var i = Math.max(c.lastIndexOf('\\'), c.lastIndexOf('/'));
        return i < 0 ? c : c.substring(i + 1);
    }

    /// One link of a parent-pid walk, with nothing decorated on yet.
    public record RawLink(long pid, String imagePath, java.util.Optional<java.time.Instant> startInstant) {}

    /// The pure parent-pid walk, with NO full-system enumeration first -- call this before
    /// ProcessTree.snapshot(), not after. Measured on this machine: a full process enumeration (which snapshot()
    /// needs, to compute descendant counts) takes some 5 ms through Toolhelp32 (60-70 ms through ProcessHandle.allProcesses(), 5+ seconds with parent() on each).
    /// That is long enough for a genuinely short-lived shell wrapper -- one that exists only to
    /// fork/exec the next stage of a pipeline -- to have already exited by the time the walk would
    /// otherwise begin, permanently truncating the chain above it (a dead process's parent can no
    /// longer be queried at all, by anyone). Reproduced directly: the same command, walked
    /// immediately, reached the real session root seven hops up; walked after a snapshot, it broke
    /// after two hops. The chain is the part of this design that must not be shortened by an
    /// avoidable delay; descendant counts are already an accepted snapshot per the design doc, so
    /// they can safely be computed second.
    ///
    /// Where the Windows chain breaks at an MSYS or Cygwin program, whose emulated fork and exec
    /// leave dead Windows parents behind, it is continued through that installation's own process
    /// table (MsysProcessTable) to the nearest live parent.
    public static List<RawLink> rawChain(long pid) {
        var chain = new ArrayList<RawLink>();
        var seen = new HashSet<Long>();
        var h = ProcessHandle.of(pid);
        while (h.isPresent() && seen.add(h.get().pid())) {
            var info = h.get().info();
            var image = info.command().orElse("(unknown)");
            chain.add(new RawLink(h.get().pid(), image, info.startInstant()));
            var next = h.get().parent();
            var child = chain.size() > 1 ? chain.get(chain.size() - 2).pid() : -1L;
            if (next.isEmpty()) next = MsysProcessTable.parentOf(h.get().pid(), image, child).filter(p -> !seen.contains(p)).flatMap(ProcessHandle::of);
            h = next;
        }
        return chain;
    }

    /// Attaches this snapshot's descendant counts to an already-captured raw chain.
    public List<AncestryNode> decorate(List<RawLink> raw) {
        return raw.stream()
            .map(l -> new AncestryNode(l.pid(), l.imagePath(), l.startInstant(), descendantCount(l.pid())))
            .toList();
    }

    /// Convenience for read-only/diagnostic callers that don't care about the ordering above
    /// (there is already a snapshot in hand, or the timing sensitivity doesn't apply). The real
    /// connection-handling path in GateServer does NOT use this -- it calls rawChain() first.
    public List<AncestryNode> chainFrom(long pid) { return decorate(rawChain(pid)); }
}
