package leasegate.core.access;

/// The three independent caps combined by minimum, and which one bound the result -- so the
/// approval window can name the reason rather than leave it mysterious. These bands are heuristic
/// and tunable on purpose: the design does not depend on getting them exactly right, only on the
/// shape (broader anchor earns less time). Each gate adds a fourth, by scope, through LeaseRules.
public final class DurationCaps {

    public record Result(int minutes, String boundBy) {}

    public static Result compute(AnchorCategory category, int hopsFromRequester, int descendantCount) {
        var byCategory = category.capMinutes;
        var byHops = byHopDistance(hopsFromRequester);
        var byDescendants = byDescendantCount(descendantCount);

        var minutes = Math.min(byCategory, Math.min(byHops, byDescendants));
        var reason = minutes == byCategory ? "anchor category (" + category + ")"
            : minutes == byHops ? "distance from requesting process (" + hopsFromRequester + " hops)"
            : "how much it covers (" + descendantCount + " processes)";
        return new Result(minutes, reason);
    }

    /// The three structural caps, then the gate's own cap by scope and anchor category. A session
    /// root or a terminal host earns nothing, whatever the gate says: no gate can make the desktop
    /// or a whole terminal an anchor.
    public static <S extends Scope<S>> Result compute(AnchorCategory category, int hopsFromRequester, int descendantCount,
                                                      S scope, LeaseRules<S> rules) {
        var base = compute(category, hopsFromRequester, descendantCount);
        if (category.capMinutes == 0) return base;
        var r = rules.capByScope(base, scope, category);
        return r.minutes() < 0 ? new Result(0, r.boundBy()) : r;
    }

    static int byHopDistance(int hops) {
        if (hops <= 2) return 1440;
        if (hops == 3) return 480;
        if (hops == 4) return 120;
        if (hops == 5) return 60;
        return 30;
    }

    /// Breadth shortens, it never refuses: an anchor is refused only for what it is (a session root, a
    /// terminal host: its category cap is 0), never for how many processes run under it. An AI agent
    /// always runs many (its shells, servers and jobs are its tools), and so does any busy program;
    /// covering more only brings the longest duration down, to `BREADTH_FLOOR` at the least. Until 0.5
    /// 30 or more live descendants made an anchor unselectable.
    static int byDescendantCount(int count) {
        if (count < 2) return 1440;
        if (count < 5) return 120;
        return BREADTH_FLOOR;
    }

    /// The shortest duration breadth alone can bring an anchor down to: the same as the hop distance's.
    public static final int BREADTH_FLOOR = 30;

    private DurationCaps() {}
}
