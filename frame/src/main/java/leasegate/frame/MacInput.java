package leasegate.frame;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;

import static java.lang.foreign.ValueLayout.*;

/// Where a key or click being handled right now came from, on macOS, and the two machine signals presence
/// needs there. JavaFX handles an AppKit event inside `-[NSApplication sendEvent:]`, so `[NSApp currentEvent]`
/// is that event; its CGEvent carries the Unix pid of the process that posted it (kCGEventSourceUnixProcessID),
/// which is 0 for the system's own devices and the poster's pid for CGEventPost and robots. macOS's own
/// protected dialogs apply the same rule. The screen lock is read from CGSessionCopyCurrentDictionary; the
/// idle time from the HID system state, which also counts events a program with Accessibility posts at the
/// HID level (presence can be kept alive that way, never started).
final class MacInput {

    static final long SOURCE_UNIX_PID = 41;
    static final int HID_SYSTEM_STATE = 1, ANY_INPUT = -1, UTF8 = 0x08000100;
    static final Linker LINKER = Linker.nativeLinker();
    static final MemorySegment NULL = MemorySegment.NULL;
    static MethodHandle getClass, selector, send, field, session, dictGet, makeString, release, boolValue, idleSeconds;
    static MemorySegment appClass, sharedApplication, currentEvent, cgEvent, lockedKey;
    static final boolean READY = bind();

    static boolean available() { return READY; }

    /// Call on the FX (AppKit main) thread while the event is being dispatched.
    static InputOrigin origin() {
        try {
            var app = (MemorySegment) send.invokeExact(appClass, sharedApplication);
            var ev = app.equals(NULL) ? NULL : (MemorySegment) send.invokeExact(app, currentEvent);
            if (ev.equals(NULL)) return InputOrigin.UNKNOWN;
            var cg = (MemorySegment) send.invokeExact(ev, cgEvent);
            if (cg.equals(NULL)) return InputOrigin.UNKNOWN;
            return (long) field.invokeExact(cg, (int) SOURCE_UNIX_PID) == 0 ? InputOrigin.DEVICE : InputOrigin.PROGRAM;
        } catch (Throwable t) { return InputOrigin.UNKNOWN; }
    }

    /// Whether the screen is locked now; false when it cannot be read.
    static boolean screenLocked() {
        try {
            var dict = (MemorySegment) session.invokeExact();
            if (dict.equals(NULL)) return false;
            try {
                var v = (MemorySegment) dictGet.invokeExact(dict, lockedKey);
                return !v.equals(NULL) && (byte) boolValue.invokeExact(v) != 0;
            } finally { release.invokeExact(dict); }
        } catch (Throwable t) { return false; }
    }

    /// Seconds since the last keyboard or mouse event at the HID level, or -1 when unknown.
    static double idleSeconds() {
        try { return (double) idleSeconds.invokeExact(HID_SYSTEM_STATE, ANY_INPUT); } catch (Throwable t) { return -1; }
    }

    static boolean bind() {
        if (!System.getProperty("os.name", "").toLowerCase().contains("mac")) return false;
        try {
            var objc = SymbolLookup.libraryLookup("/usr/lib/libobjc.A.dylib", Arena.global());
            SymbolLookup.libraryLookup("/System/Library/Frameworks/AppKit.framework/AppKit", Arena.global());
            var cg = SymbolLookup.libraryLookup("/System/Library/Frameworks/CoreGraphics.framework/CoreGraphics", Arena.global());
            var cf = SymbolLookup.libraryLookup("/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation", Arena.global());
            getClass = LINKER.downcallHandle(objc.findOrThrow("objc_getClass"), FunctionDescriptor.of(ADDRESS, ADDRESS));
            selector = LINKER.downcallHandle(objc.findOrThrow("sel_registerName"), FunctionDescriptor.of(ADDRESS, ADDRESS));
            send = LINKER.downcallHandle(objc.findOrThrow("objc_msgSend"), FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS));
            field = LINKER.downcallHandle(cg.findOrThrow("CGEventGetIntegerValueField"), FunctionDescriptor.of(JAVA_LONG, ADDRESS, JAVA_INT));
            session = LINKER.downcallHandle(cg.findOrThrow("CGSessionCopyCurrentDictionary"), FunctionDescriptor.of(ADDRESS));
            idleSeconds = LINKER.downcallHandle(cg.findOrThrow("CGEventSourceSecondsSinceLastEventType"), FunctionDescriptor.of(JAVA_DOUBLE, JAVA_INT, JAVA_INT));
            dictGet = LINKER.downcallHandle(cf.findOrThrow("CFDictionaryGetValue"), FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS));
            makeString = LINKER.downcallHandle(cf.findOrThrow("CFStringCreateWithCString"), FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, JAVA_INT));
            release = LINKER.downcallHandle(cf.findOrThrow("CFRelease"), FunctionDescriptor.ofVoid(ADDRESS));
            boolValue = LINKER.downcallHandle(cf.findOrThrow("CFBooleanGetValue"), FunctionDescriptor.of(JAVA_BYTE, ADDRESS));
            var a = Arena.global();
            appClass = (MemorySegment) getClass.invokeExact(a.allocateFrom("NSApplication"));
            sharedApplication = (MemorySegment) selector.invokeExact(a.allocateFrom("sharedApplication"));
            currentEvent = (MemorySegment) selector.invokeExact(a.allocateFrom("currentEvent"));
            cgEvent = (MemorySegment) selector.invokeExact(a.allocateFrom("CGEvent"));
            lockedKey = (MemorySegment) makeString.invokeExact(NULL, a.allocateFrom("CGSSessionScreenIsLocked"), UTF8);
            return !appClass.equals(NULL);
        } catch (Throwable t) { return false; }
    }

    private MacInput() {}
}
