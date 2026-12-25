package subvoid.blueprint;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import subvoid.api.BlockKey;
import subvoid.api.Chain;
import subvoid.api.CornerShafts;
import subvoid.api.Gear;
import subvoid.api.NineShafts;
import subvoid.api.PortKey;
import subvoid.api.Side;

/** The chains in a site. */
final class SiteChains {
    /**
     * A wheel that a chain runs on.
     *
     * @param number which one of its block
     * @param port what it turns with, a port or a shaft inside
     */
    record Wheel(BlockKey at, int number, PortKey port, Side axle) {}

    record Tie(Wheel a, Wheel b) {}

    private SiteChains() {}

    /** @param faults told about every chain that is left out, with its block */
    static List<Tie> of(Site site, Catalog catalog, BiConsumer<BlockKey, String> faults) {
        List<Tie> ties = new ArrayList<>();
        Set<List<Object>> used = new HashSet<>();
        Area.of(site.size()).each(at -> {
            String text = site.settings(at).get(Circuit.CHAIN);
            if (text == null) return;
            try {
                for (Chain.Plan plan : Chain.parse(text)) {
                    Tie tie = new Tie(wheel(site, catalog, at, plan.from()), wheel(site, catalog, at.plus(plan.way()), plan.to()));
                    boolean parallel = tie.a.axle == tie.b.axle || tie.a.axle == tie.b.axle.opposite();
                    if (!parallel || !Chain.fits(tie.a.axle, plan.way())) throw new IllegalArgumentException("The wheels have to be parallel and side by side, at most " + Chain.REACH + " blocks apart");
                    for (Wheel wheel : List.of(tie.a, tie.b)) if (!used.add(List.of(wheel.at, wheel.number))) throw new IllegalArgumentException("A wheel at " + SiteEditor.text(wheel.at) + " already has a chain");
                    ties.add(tie);
                }
            } catch (IllegalArgumentException e) {
                faults.accept(at, e.getMessage());
            }
        });
        return ties;
    }

    private static Wheel wheel(Site site, Catalog catalog, BlockKey at, String name) {
        BlockRef ref = site.contains(at) ? site.get(at) : null;
        Catalog.State state = ref == null ? null : catalog.state(ref);
        String place = SiteEditor.text(at), gears = site.settings(at).getOrDefault(Circuit.GEARS, "");
        if (state != null && name.isEmpty() && site.settings(at).containsKey(Circuit.GEAR)) {
            Gear.cogwheel(site.settings(at).get(Circuit.GEAR));
            return new Wheel(at, 0, new PortKey(at, "a"), state.port("a").side());
        }
        boolean corner = ref != null && ref.id().equals(Circuit.CORNER);
        int gear = corner ? CornerShafts.SIDES.indexOf(name) : NineShafts.named(name);
        if (state == null || gears.isEmpty() || gear < 0 || Circuit.layout(ref, gears).gears()[gear] == null) throw new IllegalArgumentException("There is no " + (name.isEmpty() ? "cogwheel" : "gear " + name) + " at " + place);
        return new Wheel(at, gear, new PortKey(at, corner ? name : NineShafts.port(gear)), state.port(corner ? name : "front").side());
    }
}
