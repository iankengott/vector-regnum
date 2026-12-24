package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.advancements.CriterionProgress;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.effect.PersistentEffectContract;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.TemporarySpellContent;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.neoforge.effect.PersistentEffectService;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;

/** All report evidence earned in-world by the same pupil, never written by the fixture. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class FullFieldworkMentorGameTests {
    private static final List<String> LAWS = List.of("heat", "flow", "light", "motion");
    private static final int SETTLE_TICKS = 44;
    private static final BlockPos PLATE = new BlockPos(6, 3, 2);
    private static final BlockPos LANTERN_A = new BlockPos(6, 3, 4);
    private static final BlockPos LANTERN_B = new BlockPos(6, 3, 6);
    private static final BlockPos MENTOR = new BlockPos(4, 2, 5);
    private static final BlockPos SCREEN = new BlockPos(3, 2, 5);
    private static final BlockPos CONTROL = new BlockPos(7, 3, 5);
    private static final String REPLY = "lesson.vector_regnum.fieldwork.";

    @GameTest(template = "empty", batch = "complete_fieldwork_mentor_isolated", timeoutTicks = 390)
    public void oneSurvivalPupilEarnsAndReportsEveryPaidFieldComparison(GameTestHelper test) {
        var scene = new Scene(test);
        scene.guard(() -> {
            scene.open();
            scene.trial(0);
        });
    }

    private record Step(String sigil, int operand) {}

    private static final class Scene {
        final GameTestHelper test;
        final ServerLevel world;
        final List<String> replies = new ArrayList<>();
        final List<Integer> lampLengths = new ArrayList<>();
        final LinkedHashMap<BlockPos, BlockState> prior = new LinkedHashMap<>();
        final UUID claimOwner = UUID.randomUUID();
        EmbeddedChannel transport;
        ServerPlayer pupil;
        Villager mentor;
        ClaimLedger.ClaimKey deniedMentor;
        boolean closed;

        Scene(GameTestHelper test) {
            this.test = test;
            world = test.getLevel();
        }

        void open() {
            var id = UUID.randomUUID();
            var cookie = CommonListenerCookie.createInitial(
                    new GameProfile(id,"field"+id.toString().substring(0,8)), false);
            pupil = new ServerPlayer(world.getServer(),world,cookie.gameProfile(),cookie.clientInformation()) {
                @Override public void sendSystemMessage(Component message, boolean overlay) {
                    if (message.getContents() instanceof TranslatableContents translated)
                        replies.add(translated.getKey());
                    super.sendSystemMessage(message, overlay);
                }
            };
            var connection = new Connection(PacketFlow.SERVERBOUND);
            transport = new EmbeddedChannel(connection);
            world.getServer().getPlayerList().placeNewPlayer(connection,pupil,cookie);
            pupil.setGameMode(GameType.SURVIVAL);
            pupil.setNoGravity(true);
            test.assertTrue(!pupil.isCreative() && !pupil.hasPermissions(2),"authenticated nonoperator survival pupil");
            // One isolated starting balance only. All eight casts still pay and settle normally.
            ManaData.setForTesting(pupil,5_000,5_000);

            for (int z = 2; z <= 6; z++) for (int x = 1; x <= 6; x++) for (int y = 2; y <= 4; y++)
                put(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState());
            put(PLATE,Blocks.COPPER_BLOCK.defaultBlockState());
            put(PLATE.north(),Blocks.COPPER_BLOCK.defaultBlockState());
            put(PLATE.south(),Blocks.COPPER_BLOCK.defaultBlockState());
            put(LANTERN_A,Blocks.AMETHYST_BLOCK.defaultBlockState());
            put(LANTERN_B,Blocks.AMETHYST_BLOCK.defaultBlockState());
            put(CONTROL,Blocks.GLASS.defaultBlockState());
            spawnMentor();
            aim(MENTOR.getZ(),mentor.getBoundingBox().getCenter());
            test.assertValueEqual(command("lesson begin"),1,"pupil opted in with the ordinary command");
            test.assertTrue(lesson().getBoolean("enrolled"),"public lesson command enrolled the pupil");
            assertProgress(0);
            assertReportDenied("incomplete");
            mentor.discard();
            mentor=null;
        }

        void trial(int index) {
            if (index == 8) {
                report();
                return;
            }
            int heatBefore = temperature(PLATE);
            var receiver = index == 2 ? PLATE.north() : PLATE.south();
            int receiverBefore = temperature(receiver);
            var light = index == 4 ? LANTERN_A : LANTERN_B;
            var oldEffects = PersistentEffectService.ownedBy(pupil).stream()
                    .map(PersistentEffectContract::effectId).collect(Collectors.toSet());
            List<Step> design = switch (index) {
                case 0 -> List.of(new Step("HEAT",16));
                case 1 -> List.of(new Step("HEAT",32));
                case 2,3 -> List.of(new Step("HEAT",120),new Step("LINK",index == 2 ? 3 : 4),new Step("CONDUCT",128));
                case 4,5 -> List.of(new Step("HEAT",96),new Step("RADIATE",index == 4 ? 40 : 60));
                case 6,7 -> List.of(new Step("AXIS",index == 6 ? 6 : 2),new Step("FORCE",36));
                default -> throw new IllegalArgumentException("Unknown trial: "+index);
            };
            BlockPos focus = index == 4 || index == 5 ? light : PLATE;
            aim(focus.getZ(),Vec3.atCenterOf(test.absolutePos(focus)));
            test.assertValueEqual(command("circle new field_trial_"+index),1,"ordinary draft created");
            for (int slot=0;slot<design.size();slot++) {
                var step=design.get(slot);
                test.assertValueEqual(command("circle place 0 "+slot+" VM_"+step.sigil()),1,"ordinary sigil slot");
                test.assertValueEqual(command("circle parameter 0 "+slot+" "+step.operand()),1,"ordinary sigil input");
            }
            test.assertValueEqual(command("circle place 0 "+design.size()+" EXECUTE"),1,"ordinary execute sigil");
            double before = ManaData.available(pupil);
            var quote = CircleAuthoringService.quote(pupil,CastingMethod.BARE).orElseThrow();
            test.assertTrue(quote.finalCost().mana() > 0,"real nonzero paid quote");
            test.assertValueEqual(command("circle cast"),1,"admitted actual paid pupil cast "+index);
            test.assertValueEqual(CastingResourceService.activeCount(pupil.getUUID()),1,"one real pending escrow");
            test.assertTrue(Math.abs(before - ManaData.available(pupil)
                            - quote.finalCost().mana() - quote.finalCost().upkeep()) < 1e-7,
                    "ordinary cast reserved exact quoted cost, including real lease upkeep if any");
            test.runAfterDelay(SETTLE_TICKS, () -> guard(() -> {
                test.assertTrue(!NeoForgeVmService.hasActiveSpell(pupil.getUUID())
                                && CastingResourceService.activeCount(pupil.getUUID()) == 0
                                && ManaData.available(pupil) <= before - quote.finalCost().mana() + 1e-7,
                        "trial settled and base payment was not refunded: "+index);
                switch (index) {
                    case 0,1 -> {
                        int input=design.getFirst().operand();
                        int actual=temperature(PLATE)-heatBefore;
                        test.assertTrue(actual >= input-3 && actual <= input,
                                "ordinary "+input+" input produced actual bounded warming: "+actual);
                    }
                    case 2,3 -> test.assertTrue(temperature(receiver) > receiverBefore + 8,
                            "nonzero actual heat reached the selected "+(index == 2 ? "north":"south")+" receiver");
                    case 4,5 -> {
                        int duration=(index == 4 ? 40 : 60)*10;
                        test.assertBlockPresent(TemporarySpellContent.mageLight(),light.west());
                        var newEffects=PersistentEffectService.ownedBy(pupil).stream()
                                .filter(effect->!oldEffects.contains(effect.effectId())).toList();
                        test.assertValueEqual(newEffects.size(),1,"one real lamp lease");
                        var lease=newEffects.getFirst();
                        test.assertValueEqual(lease.handles().size(),1,"lease contains only this output block");
                        test.assertValueEqual(lease.naturalDeadlineTick()-lease.startTick(),(long)duration,
                                "two actual lamp lengths, not an input-only badge");
                        lampLengths.add(duration);
                    }
                    case 6 -> test.assertTrue(pupil.getKnownMovement().x > .1
                                    && Math.abs(pupil.getKnownMovement().y) < 1e-9,
                            "first self-force really changed eastward motion");
                    case 7 -> test.assertTrue(pupil.getKnownMovement().y > .1,
                            "second self-force really changed upward motion");
                    default -> throw new IllegalStateException();
                }
                test.assertBlockPresent(Blocks.GLASS,CONTROL);
                assertProgress(index+1);
                trial(index+1);
            }));
        }

        void report() {
            test.assertValueEqual(lampLengths,List.of(400,600),"both separately paid lamp lifetimes observed");
            aim(MENTOR.getZ(),Vec3.atCenterOf(test.absolutePos(MENTOR.above())));
            assertReportDenied("no_mentor");

            spawnMentor();
            aim(MENTOR.getZ(),mentor.getBoundingBox().getCenter());
            put(SCREEN,Blocks.STONE.defaultBlockState());
            put(SCREEN.above(),Blocks.STONE.defaultBlockState());
            assertReportDenied("no_mentor");
            put(SCREEN,Blocks.AIR.defaultBlockState());
            put(SCREEN.above(),Blocks.AIR.defaultBlockState());

            var key=MultiplayerLifecycleService.key(world,mentor.blockPosition());
            var data=SpellGroundTrial.get(world);
            var claimed=data.ledger().claim(key,claimOwner,"",ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(claimed.accepted() && data.replace(claimed.ledger()),"actual foreign claim at visible mentor");
            deniedMentor=key;
            assertReportDenied("no_mentor");
            releaseClaim();

            var inventory=pupil.getInventory().save(new ListTag());
            var before=lesson().copy();
            var effects=PersistentEffectService.ownedBy(pupil);
            var blockStates=new LinkedHashMap<BlockPos,BlockState>();
            prior.keySet().forEach(pos->blockStates.put(pos,world.getBlockState(pos)));
            double mana=ManaData.available(pupil), capacity=ManaData.capacity(pupil);
            assertReply("reported",1);
            var award=criterion("field_report","completed").getObtained();
            test.assertTrue(award!=null && proof().getBoolean("reported_to_mentor"),
                    "visible eligible librarian granted the one report criterion and durable marker");
            var after=lesson().copy();
            var allowed=before.getCompound("published_comparisons_v1");
            allowed.putBoolean("reported_to_mentor",true);
            before.put("published_comparisons_v1",allowed);
            test.assertValueEqual(after,before,"only the report marker, not evidence or enrollment, was changed");
            assertReply("already_reported",1);
            test.assertValueEqual(criterion("field_report","completed").getObtained(),award,
                    "repeat did not grant a second advancement occurrence");
            test.assertValueEqual(lesson(),after,"repeat did not change teaching data");
            test.assertValueEqual(pupil.getInventory().save(new ListTag()),inventory,"mentor gifted no item or journal");
            test.assertValueEqual(ManaData.available(pupil),mana,"report did not replenish or debit mana");
            test.assertValueEqual(ManaData.capacity(pupil),capacity,"report did not grant mana capacity");
            test.assertValueEqual(PersistentEffectService.ownedBy(pupil),effects,"report did not add or modify a spell");
            blockStates.forEach((pos,state)->test.assertValueEqual(world.getBlockState(pos),state,
                    "report did not alter the measured scene: "+pos));
            close();
            test.succeed();
        }

        void assertProgress(int trials) {
            int[] first={16,3,40,6};
            for (int i=0;i<LAWS.size();i++) {
                var law=LAWS.get(i);
                int expected=trials>=i*2+2 ? -1 : trials==i*2+1 ? first[i] : 0;
                test.assertValueEqual(proof().getInt(law),expected,"only actual settled comparison progress: "+law);
                test.assertValueEqual(criterion("fieldwork",law).isDone(),expected==-1,"real comparison award: "+law);
            }
            test.assertFalse(criterion("field_report","completed").isDone(),"trials do not award a report themselves");
        }

        void assertReportDenied(String reason) {
            var old=lesson().copy();
            double before=ManaData.available(pupil);
            assertReply(reason,0);
            test.assertValueEqual(lesson(),old,"report denial did not mutate proof or consent");
            test.assertValueEqual(ManaData.available(pupil),before,"report denial did not change mana");
            test.assertFalse(criterion("field_report","completed").isDone(),"report denial cannot award the criterion");
        }

        void assertReply(String key, int status) {
            replies.clear();
            test.assertValueEqual(command("lesson report"),status,"actual report result "+key);
            test.assertValueEqual(replies,List.of(REPLY+key),"actual private report feedback");
        }

        void spawnMentor() {
            mentor=test.spawn(EntityType.VILLAGER,MENTOR);
            mentor.setNoAi(true);
            mentor.setNoGravity(true);
            mentor.setVillagerData(mentor.getVillagerData().setProfession(VillagerProfession.LIBRARIAN));
        }

        void aim(int z,Vec3 goal) {
            var feet=Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(1,2,z)));
            pupil.moveTo(feet.x,feet.y,feet.z,0,0);
            pupil.setDeltaMovement(Vec3.ZERO);
            pupil.setKnownMovement(Vec3.ZERO);
            pupil.lookAt(EntityAnchorArgument.Anchor.EYES,goal);
            pupil.connection.teleport(feet.x,feet.y,feet.z,pupil.getYRot(),pupil.getXRot());
            test.assertTrue(pupil.getViewVector(1).dot(goal.subtract(pupil.getEyePosition()).normalize())>.999999,
                    "actual live eye and head are pinned to the measured target");
        }

        int temperature(BlockPos local) {
            var pos=test.absolutePos(local);
            return ThermalStorage.get(world).read(pos,world.getBlockState(pos),world.getGameTime()).heat();
        }

        CompoundTag lesson() {
            return pupil.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                    .getCompound("vector_regnum.teaching_v1");
        }

        CompoundTag proof() { return lesson().getCompound("published_comparisons_v1"); }

        CriterionProgress criterion(String advancement,String criterion) {
            var id=ResourceLocation.fromNamespaceAndPath("vector_regnum","progression/"+advancement);
            var definition=world.getServer().getAdvancements().get(id);
            if (definition==null) throw new IllegalStateException("Missing advancement "+id);
            return pupil.getAdvancements().getOrStartProgress(definition).getCriterion(criterion);
        }

        int command(String command) {
            try {
                return world.getServer().getCommands().getDispatcher().execute("vectorregnum "+command,
                        pupil.createCommandSourceStack().withPermission(0));
            } catch (CommandSyntaxException failure) {
                throw new IllegalStateException("Survival command failed: "+command,failure);
            }
        }

        void put(BlockPos local,BlockState state) {
            var pos=test.absolutePos(local);
            var chunk=world.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
            test.assertTrue(chunk!=null,"fixture only modifies an already-loaded arena position "+pos);
            if (!prior.containsKey(pos)) {
                var old=chunk.getBlockState(pos);
                test.assertTrue(!old.hasBlockEntity() && chunk.getBlockEntities().get(pos)==null,
                        "cannot replace a prior block entity in the arena");
                prior.put(pos,old);
            }
            world.setBlock(pos,state,Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
        }

        void releaseClaim() {
            if (deniedMentor==null) return;
            var data=SpellGroundTrial.get(world);
            var released=data.ledger().release(deniedMentor,claimOwner,false);
            if (released.accepted()) data.replace(released.ledger());
            deniedMentor=null;
        }

        void guard(Runnable action) {
            try { action.run(); }
            catch (RuntimeException | Error failure) { close(); throw failure; }
        }

        void close() {
            if (closed) return;
            closed=true;
            releaseClaim();
            if (mentor!=null) mentor.discard();
            if (pupil!=null) {
                PersistentEffectService.ownedBy(pupil).forEach(effect ->
                        PersistentEffectService.cancelCommitted(world.getServer(),effect.effectId()));
                var players=world.getServer().getPlayerList();
                if (players.getPlayer(pupil.getUUID())==pupil) players.remove(pupil);
            }
            prior.reversed().forEach((pos,state)->world.setBlock(pos,state,
                    Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE));
            if (transport!=null) transport.finishAndReleaseAll();
        }
    }
}
