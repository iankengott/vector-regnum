package vectorregnum.neoforge;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.core.circle.SpellArtifactPersistence;
import vectorregnum.neoforge.progression.ManaReservoirBlockEntity;
import vectorregnum.neoforge.progression.ProgressionContent;

/** A circle cut into the ground sends off what is poured into it. All of that has to be somewhere afterwards. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class GreatCarvingGameTests {
    private static final BlockPos ANCHOR = new BlockPos(3, 2, 3), RIM = new BlockPos(6, 1, 3), STAND = new BlockPos(7, 2, 3);
    private static final List<BlockPos> TANKS = List.of(new BlockPos(3, 0, 6), new BlockPos(3, 0, 0), new BlockPos(0, 0, 3), new BlockPos(6, 0, 3));

    private static final class Place implements AutoCloseable {
        final GameTestHelper test;
        final ServerPlayer mage;
        final LooseMana loose;
        SpellTabletBlockEntity tablet;
        boolean stands = true, open = true;

        Place(GameTestHelper test) {
            this.test = test;
            loose = LooseMana.get(test.getLevel());
            loose.emptyForTesting();
            clear();
            for (int x = -1; x < 8; x++) for (int z = -1; z < 8; z++) {
                test.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                test.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            }
            mage = SpellLinkGameTests.join(test, STAND).player();
            mage.setInvulnerable(true);
            ManaData.growCapacity(mage, 5_000);
            ManaData.refill(mage);
            test.onEachTick(() -> { if (open && stands) hold(STAND); });
        }

        void hold(BlockPos at) {
            mage.setPos(Vec3.atBottomCenterOf(test.absolutePos(at)));
            mage.setDeltaMovement(Vec3.ZERO);
            mage.setKnownMovement(Vec3.ZERO);
        }

        void circle(PlacedSigil... sigils) {
            test.setBlock(ANCHOR, SpellMediaContent.engravedSpellCircle());
            tablet = test.getBlockEntity(ANCHOR);
            var tag = new CompoundTag();
            tag.putString(SpellTabletBlockEntity.PAYLOAD_KEY, SpellArtifactPersistence.encode(SpellArtifact.engraving("carving", new MagicCircle(1, "carving", "Up", 2, 64, List.of(sigils)))));
            tablet.loadWithComponents(tag, test.getLevel().registryAccess());
        }

        void tanks(int each) {
            for (var at : TANKS) {
                test.setBlock(at, ProgressionContent.RESONANT_VAULT.get());
                var tag = new CompoundTag();
                tag.putInt("stored_mana", each);
                tag.putString("affinity", "light");
                ManaReservoirBlockEntity store = test.getBlockEntity(at);
                store.loadWithComponents(tag, test.getLevel().registryAccess());
            }
        }

        int stored() {
            int all = 0;
            for (var at : TANKS) if (test.getLevel().getBlockEntity(test.absolutePos(at)) instanceof ManaReservoirBlockEntity store) all += store.stored();
            return all;
        }

        void clear() {
            for (Entity body : test.getLevel().getEntitiesOfClass(Entity.class, new AABB(test.absolutePos(ANCHOR)).inflate(24, 200, 24)))
                if (!(body instanceof Player) && (body instanceof LivingEntity || body instanceof FallingBlockEntity || body instanceof net.minecraft.world.entity.item.ItemEntity)) body.discard();
        }

        void guarded(Runnable work) {
            boolean passed = false;
            try {
                work.run();
                passed = true;
            } finally {
                if (!passed) close();
            }
        }

        @Override public void close() {
            open = false;
            GreatCarvings.cancel(mage.getUUID());
            ManaFountains.cancel(mage.getUUID());
            SpellWell.cancel(mage.getUUID());
            var players = test.getLevel().getServer().getPlayerList();
            if (players.getPlayers().contains(mage)) players.remove(mage);
            clear();
            for (int x = -1; x < 8; x++) for (int z = -1; z < 8; z++) for (int y = -1; y < 2; y++) test.setBlock(new BlockPos(x, y, z), Blocks.STONE);
            test.setBlock(ANCHOR, Blocks.AIR);
            loose.emptyForTesting();
        }
    }

    private static PlacedSigil sigil(int slot, String type, double... amount) {
        return new PlacedSigil(new CircleCoordinate(0, slot), type, amount.length == 0 ? List.of() : List.of(CircleValue.number(amount[0])));
    }

    private static PlacedSigil[] jet() { return new PlacedSigil[]{sigil(0, "VM_AXIS", 2), sigil(1, "VM_JET", 1), sigil(2, "EXECUTE")}; }

    private static void near(GameTestHelper test, double actual, double expected, String what) {
        test.assertTrue(Math.abs(actual - expected) <= 1e-6 * Math.max(1, Math.abs(expected)) + 1e-3, what + ": " + actual + ", not " + expected);
    }

    @GameTest(template = "empty", timeoutTicks = 260, batch = "great_carving_books")
    public void allThatIsPouredInIsSomewhereAfterwards(GameTestHelper test) {
        var place = new Place(test);
        place.guarded(() -> {
            place.circle(jet());
            place.tanks(8_000);
            double before = ManaData.available(place.mage);
            test.assertTrue(GreatCarvings.carve(place.mage, test.absolutePos(ANCHOR), 3), "stone can be cut");
            test.assertTrue(ManaData.available(place.mage) < before, "cutting costs mana");
            var body = test.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(3, 3, 3));
            body.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(1_000);
            body.setHealth(1_000);
            double feet = body.getY(), had = ManaData.available(place.mage), most[] = {feet};
            var pour = GreatCarvings.touch(place.mage, test.absolutePos(RIM));
            test.assertTrue(pour != null && pour.stores.size() == 4, "a touch on the rim opens it");
            // The bent space high in the flow can hurl a body back down, and a driven landing breaks the ground.
            var driven = new double[1];
            var fell = new String[1];
            test.onEachTick(() -> {
                most[0] = Math.max(most[0], body.getY());
                if (fell[0] == null && !test.getBlockState(new BlockPos(3, 1, 3)).is(Blocks.STONE))
                    fell[0] = "ground gone at tick " + test.getTick() + ", body at " + (body.getY() - feet) + " after falling at " + driven[0];
                driven[0] = -body.getDeltaMovement().y;
            });
            test.runAfterDelay(80, () -> place.guarded(() -> {
                var flow = pour.fountain;
                VectorRegnumMod.LOGGER.info("CARVING given={} sent={} warmed={} faded={} stored={} height={} core={} density={} books: motion={} bodies={} ground={} gone={} bolts={} space={} loose={} held={} rose={} hurt={}",
                        pour.given, pour.sent, pour.warmed, pour.faded, place.stored(), flow.flow.height(), flow.flow.radius(10), flow.flow.density(10), flow.books.motion, flow.books.bodies, flow.books.ground,
                        flow.books.gone, flow.books.bolts, flow.books.space, flow.books.loose, flow.held(), most[0] - feet, 1_000 - body.getHealth());
                VectorRegnumMod.LOGGER.info("CARVING {} broken={} escaped={}", fell[0], place.tablet.broken().stream().map(at -> at.subtract(test.absolutePos(ANCHOR)).toShortString() + " " + test.getLevel().getBlockState(at)).toList(), pour.escaped);
                near(test, pour.given, pour.sent + pour.warmed + pour.faded + pour.cooling + pour.escaped, "the grooves lose nothing");
                near(test, flow.books.poured, flow.books.spent() + flow.held(), "the flow loses nothing");
                near(test, 32_000 - place.stored() + had - ManaData.available(place.mage), pour.given, "it all came from the stores and the hand");
                test.assertTrue(pour.warmed > 0, "the grooves get warm");
                test.assertTrue(pour.escaped > 0 == !place.tablet.broken().isEmpty(), "mana gets out where the ground broke, and only there");
                test.assertTrue(flow.books.bolts > 0 && flow.books.space > 0 && flow.books.ground > 0, "dense mana throws bolts, bends space and warms the ground");
                test.assertTrue(most[0] > feet + 2, "it drags a body up: " + (most[0] - feet));
                test.assertTrue(body.getHealth() < 990, "and burns it: " + body.getHealth());
                GreatCarvings.touch(place.mage, test.absolutePos(RIM));
            }));
            test.runAfterDelay(84, () -> place.guarded(() -> {
                int left = place.stored();
                test.runAfterDelay(10, () -> place.guarded(() -> {
                    test.assertTrue(place.stored() == left, "a second touch shuts it");
                    place.close();
                    test.succeed();
                }));
            }));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "great_carving_sand")
    public void whatLiesLooseOnTheGroovesFliesOff(GameTestHelper test) {
        var place = new Place(test);
        place.guarded(() -> {
            place.circle(jet());
            place.tanks(8_000);
            test.assertTrue(GreatCarvings.carve(place.mage, test.absolutePos(ANCHOR), 3), "cut");
            for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) if (x != 3 || z != 3) test.setBlock(new BlockPos(x, 2, z), Blocks.SAND);
            var strokes = place.tablet.shape().strokes().stream().map(BlockPos::above).filter(pos -> test.getLevel().getBlockState(pos).is(Blocks.SAND)).toList();
            test.assertTrue(strokes.size() > 10, "the grooves are covered");
            test.assertTrue(GreatCarvings.touch(place.mage, test.absolutePos(RIM.above())) != null, "the sand on the rim passes a touch on");
            test.runAfterDelay(60, () -> place.guarded(() -> {
                long bare = strokes.stream().filter(pos -> !test.getLevel().getBlockState(pos).is(Blocks.SAND)).count();
                VectorRegnumMod.LOGGER.info("CARVING bare={} of {}", bare, strokes.size());
                test.assertTrue(bare > strokes.size() / 2, "the flow blows them free: " + bare + " of " + strokes.size());
                place.close();
                for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) test.setBlock(new BlockPos(x, 2, z), Blocks.AIR);
                test.succeed();
            }));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "great_carving_gap")
    public void aGapLeaksAndIsRememberedAndWalkingAwayShutsIt(GameTestHelper test) {
        var place = new Place(test);
        place.guarded(() -> {
            place.circle(jet());
            place.tanks(4_000);
            test.assertTrue(GreatCarvings.carve(place.mage, test.absolutePos(ANCHOR), 3), "cut");
            test.setBlock(new BlockPos(3, 1, 6), Blocks.AIR);
            var pour = GreatCarvings.touch(place.mage, test.absolutePos(RIM));
            test.assertTrue(pour != null, "open");
            test.runAfterDelay(40, () -> place.guarded(() -> {
                near(test, pour.escaped, (pour.escaped + pour.sent) / 32, "one gap lets a part in 32 out");
                var saved = place.tablet.saveWithFullMetadata(test.getLevel().registryAccess());
                var copy = new SpellTabletBlockEntity(place.tablet.getBlockPos(), place.tablet.getBlockState());
                copy.loadWithComponents(saved, test.getLevel().registryAccess());
                test.assertTrue(copy.carvedSize() == 3 && copy.broken().equals(place.tablet.broken()) && copy.broken().size() == 1, "a save keeps the carving and its gap");
                place.stands = false;
                place.hold(new BlockPos(16, 2, 3));
            }));
            test.runAfterDelay(44, () -> place.guarded(() -> {
                double given = pour.given;
                test.runAfterDelay(8, () -> place.guarded(() -> {
                    test.assertTrue(pour.given == given, "nobody holds it open any more");
                    place.close();
                    test.succeed();
                }));
            }));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "great_carving_others")
    public void anotherSpellPoursNothingAndASmallJetKeepsItsBooks(GameTestHelper test) {
        var place = new Place(test);
        place.guarded(() -> {
            place.circle(sigil(0, "VM_HEAT", 40), sigil(1, "EXECUTE"));
            place.tanks(1_000);
            test.assertTrue(GreatCarvings.carve(place.mage, test.absolutePos(ANCHOR), 3), "any circle can be cut");
            test.assertTrue(GreatCarvings.touch(place.mage, test.absolutePos(RIM)) == null && place.stored() == 4_000, "only a jet sends mana off");
            var from = Vec3.atCenterOf(test.absolutePos(new BlockPos(3, 3, 3)));
            var flow = ManaFountains.open(place.mage, from, new Vec3(0, 1, 0), ManaFountains.PAGE);
            for (int i = 0; i < 4; i++) test.runAfterDelay(i, () -> flow.pour(64, 1));
            test.runAfterDelay(30, () -> place.guarded(() -> {
                VectorRegnumMod.LOGGER.info("JET books motion={} bodies={} ground={} gone={} bolts={} space={} loose={} held={}", flow.books.motion, flow.books.bodies, flow.books.ground, flow.books.gone,
                        flow.books.bolts, flow.books.space, flow.books.loose, flow.held());
                near(test, flow.books.poured, 256, "poured");
                near(test, flow.books.spent() + flow.held(), 256, "a small one loses nothing either");
                test.assertTrue(flow.books.space < 1, "and hardly bends space");
                place.close();
                test.succeed();
            }));
        });
    }
}
