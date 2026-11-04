package leasegate.frame;

/// A gate shows its name in capitals unless its app opts in to keep its own spelling. The default must not change for any
/// existing app, a mixed-case name included. Prints PASS or FAIL lines; exit code 1 on any FAIL.
public final class BrandShownTrial {

    static int failed;

    public static void main(String[] args) {
        var plain = new Brand("gitgate", "#2e7d32", GateIcons.leasegate());
        check("default: gitgate is shown as GITGATE", plain.shown().equals("GITGATE"));
        var mixedDefault = new Brand("WhatsappFx", "#12866a", GateIcons.leasegate());
        check("default is unchanged for a mixed-case name: WHATSAPPFX", mixedDefault.shown().equals("WHATSAPPFX"));
        var kept = new Brand("WhatsappFx", "#12866a", GateIcons.leasegate(), true);
        check("keepCase: WhatsappFx stays WhatsappFx", kept.shown().equals("WhatsappFx"));
        check("keepCase applies to another name too", kept.shown("WhatsappFx 2").equals("WhatsappFx 2"));
        check("the three-argument constructor does not keep case", !plain.keepCase());
        System.exit(failed == 0 ? 0 : 1);
    }

    static void check(String what, boolean ok) {
        if (!ok) failed++;
        System.out.println((ok ? "PASS " : "FAIL ") + what);
    }
}
