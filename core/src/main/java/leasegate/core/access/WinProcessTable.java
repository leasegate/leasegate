package leasegate.core.access;

import module java.base;

import static java.lang.foreign.ValueLayout.*;

/// Every (pid, parent pid) pair on the machine from ONE Toolhelp32 snapshot, a few milliseconds.
/// ProcessHandle.parent() on Windows takes a snapshot of its own for each call, about 25 ms apiece,
/// so asking it for every process (340 of them) took 5 to 8 seconds (PRP 32).
final class WinProcessTable {

    static final int TH32CS_SNAPPROCESS = 2;
    /// PROCESSENTRY32W on 64-bit Windows: dwSize 0, cntUsage 4, th32ProcessID 8, th32DefaultHeapID 16,
    /// th32ModuleID 24, cntThreads 28, th32ParentProcessID 32, pcPriClassBase 36, dwFlags 40, szExeFile 44 (260 WCHARs).
    static final int ENTRY_SIZE = 568, PID = 8, PPID = 32;

    static final MethodHandle SNAPSHOT, FIRST, NEXT, CLOSE;
    static final boolean AVAILABLE;

    static {
        MethodHandle snap = null, first = null, next = null, close = null;
        var ok = false;
        try {
            if (System.getProperty("os.name", "").toLowerCase().contains("win") && ValueLayout.ADDRESS.byteSize() == 8) {
                var lib = SymbolLookup.libraryLookup("kernel32", Arena.global());
                var linker = Linker.nativeLinker();
                snap = linker.downcallHandle(lib.find("CreateToolhelp32Snapshot").orElseThrow(),
                    FunctionDescriptor.of(ADDRESS, JAVA_INT, JAVA_INT));
                first = linker.downcallHandle(lib.find("Process32FirstW").orElseThrow(), FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));
                next = linker.downcallHandle(lib.find("Process32NextW").orElseThrow(), FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));
                close = linker.downcallHandle(lib.find("CloseHandle").orElseThrow(), FunctionDescriptor.of(JAVA_INT, ADDRESS));
                ok = true;
            }
        } catch (Throwable t) {
            ok = false;
        }
        SNAPSHOT = snap; FIRST = first; NEXT = next; CLOSE = close;
        AVAILABLE = ok;
    }

    /// parent pid -> child pids, or empty when this is not Windows or the call failed (the caller
    /// then falls back to ProcessHandle).
    static Optional<Map<Long, List<Long>>> childrenByParent() {
        if (!AVAILABLE) return Optional.empty();
        try (var arena = Arena.ofConfined()) {
            var h = (MemorySegment) SNAPSHOT.invokeExact(TH32CS_SNAPPROCESS, 0);
            if (h.address() == -1L || h.address() == 0L) return Optional.empty();
            try {
                var entry = arena.allocate(ENTRY_SIZE);
                entry.set(JAVA_INT, 0, ENTRY_SIZE);
                var kids = new HashMap<Long, List<Long>>();
                var more = (int) FIRST.invokeExact(h, entry);
                if (more == 0) return Optional.empty();
                while (more != 0) {
                    var pid = entry.get(JAVA_INT, PID) & 0xFFFFFFFFL;
                    var ppid = entry.get(JAVA_INT, PPID) & 0xFFFFFFFFL;
                    if (pid != 0 && pid != ppid) kids.computeIfAbsent(ppid, k -> new ArrayList<>()).add(pid);
                    more = (int) NEXT.invokeExact(h, entry);
                }
                return Optional.of(kids);
            } finally {
                var ignored = (int) CLOSE.invokeExact(h);
            }
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    private WinProcessTable() {}
}
