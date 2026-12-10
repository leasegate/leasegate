package leasegate.ui;

/// Opens a web page in the user's browser by the platform's own opener, without java.awt.
public final class WebLinks {

    public static void browse(String url) {
        var uri = java.net.URI.create(url);
        if (!"https".equals(uri.getScheme()) && !"http".equals(uri.getScheme())) return;
        var os = System.getProperty("os.name", "");
        var cmd = os.startsWith("Windows") ? new String[]{"rundll32", "url.dll,FileProtocolHandler", uri.toString()}
            : new String[]{os.startsWith("Mac") ? "open" : "xdg-open", uri.toString()};
        try { new ProcessBuilder(cmd).start(); } catch (java.io.IOException e) { System.err.println("cannot open " + uri + ": " + e.getMessage()); }
    }

    private WebLinks() {}
}
