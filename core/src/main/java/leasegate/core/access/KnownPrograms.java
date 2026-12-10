package leasegate.core.access;

import java.util.Set;

/// A correction, not the mechanism: category is decided from structural signals first (position,
/// live descendant count, whether children are themselves shells), and this list only refines an
/// otherwise-structural answer. An unrecognised program degrades to the structural answer rather
/// than to an error, so this list is deliberately small and editable rather than exhaustive.
///
/// Names are the image's file name, lower-cased: `explorer.exe` on Windows, `zsh` on macOS, so
/// one list serves both.
public final class KnownPrograms {

    /// The desktop shell, and the system processes above or beside it: an approval anchored at any
    /// of these would reach everything the user runs.
    public static final Set<String> SESSION_ROOTS = Set.of("explorer.exe", "launchd",
        "services.exe", "wininit.exe", "winlogon.exe", "svchost.exe", "lsass.exe", "csrss.exe", "smss.exe",
        "system", "runtimebroker.exe", "taskhostw.exe", "userinit.exe", "dllhost.exe");

    public static final Set<String> TERMINAL_HOSTS = Set.of(
        "windowsterminal.exe", "tabby.exe", "wt.exe", "mintty.exe", "conemu64.exe", "alacritty.exe", "tabs.exe", "fxterm-tabs.exe", "wezterm-gui.exe",
        "terminal", "iterm2", "tabby", "warp", "ghostty", "alacritty", "kitty", "wezterm-gui");

    public static final Set<String> SHELLS = Set.of(
        "cmd.exe", "powershell.exe", "pwsh.exe", "bash.exe", "sh.exe", "zsh.exe", "fish.exe",
        "zsh", "bash", "sh", "fish", "dash", "pwsh", "login");

    public static final Set<String> AGENTS = Set.of("claude.exe", "claude");

    /// Claude Code's native installer on macOS runs `~/.local/share/claude/versions/<version>`, so
    /// the image's own name is a version number; the folder is what says what it is. On Windows, when
    /// Claude Code updates itself while running, it renames its running program to
    /// `claude.exe.old.<time>.<pid>`, which is still the same agent session.
    public static boolean isAgent(AncestryNode n) {
        var name = n.imageName();
        return AGENTS.contains(name) || name.startsWith("claude.exe.old.") || n.imagePath().replace('\\', '/').contains("/claude/versions/");
    }

    private KnownPrograms() {}
}
