package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.core.circle.SpellArtifactPersistence;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.SpellMediaContent;
import vectorregnum.neoforge.SpellTabletBlockEntity;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class TabletAdmissionGameTests {
    private static final BlockPos TABLET = new BlockPos(5, 2, 3);
    private static final String PAYLOAD = "vector_regnum_artifact";

    @GameTest(template = "empty", timeoutTicks = 165, batch = "tablet_claim_windup_isolated")
    public void tabletClaimDenialAndWindupRevocationDoNotMutateTheCarving(GameTestHelper test) {
        var world = test.getLevel();
        var owner = survival(test, new BlockPos(3, 2, 3));
        var guest = survival(test, new BlockPos(3, 2, 4));
        try {
            test.setBlock(TABLET.below(), Blocks.AMETHYST_BLOCK);
            test.setBlock(TABLET, SpellMediaContent.carvedTablet());
            var pos = test.absolutePos(TABLET);
            SpellTabletBlockEntity tablet = test.getBlockEntity(TABLET);
            var design = new MagicCircle(1, "secure-heat", "Secured heat", 1, 8, List.of(
                    new PlacedSigil(new CircleCoordinate(0, 0), "VM_HEAT",
                            List.of(new CircleValue.NumberValue("32"))),
                    new PlacedSigil(new CircleCoordinate(0, 1), "EXECUTE")));
            var ready = SpellArtifact.tablet("claim-tested-tablet", design);
            String before = SpellArtifactPersistence.encode(ready);
            var tag = tablet.saveWithFullMetadata(world.registryAccess());
            tag.putString(PAYLOAD, before);
            tablet.loadWithComponents(tag, world.registryAccess());
            var claimData = SpellGroundTrial.get(world);
            var key = MultiplayerLifecycleService.key(world, pos);
            var owned = claimData.ledger().claim(key, owner.getUUID(), "", ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(owned.accepted() && claimData.replace(owned.ledger()), "owner-only claim created");
            try {
                test.assertTrue(tablet.mayActivate(owner), "survival owner can reach the claimed tablet");
                test.assertFalse(tablet.mayActivate(guest), "guest is denied at the same reach");
                tablet.activate(guest);
                test.assertValueEqual(before, payload(test, tablet), "denial leaves READY payload byte-for-byte intact");
                test.assertValueEqual(5_000.0, ManaData.available(guest), "denial never reserves guest mana");

                tablet.activate(owner);
                var installed = SpellArtifactPersistence.decode(payload(test, tablet));
                test.assertValueEqual(SpellArtifact.State.INSTALLED, installed.state(), "authorized first activation installs");
                test.assertValueEqual(0L, installed.successfulActivations(), "wind-up is not a completed cast");
                test.assertTrue(ManaData.available(owner) < 5_000.0, "authorized cast reserves mana");
            } catch (RuntimeException failure) {
                clearClaim(claimData, key, owner, guest);
                throw failure;
            }

            test.runAfterDelay(70, () -> {
                try {
                    var saved = payload(test, tablet);
                    test.assertValueEqual(1L, SpellArtifactPersistence.decode(saved).successfulActivations(),
                            "authorized live cast updates the success counter once");
                    double beforeWindup = ManaData.available(owner);
                    tablet.activate(owner);
                    test.assertTrue(ManaData.available(owner) < beforeWindup, "second cast starts its wind-up");
                    var released = claimData.ledger().release(key, owner.getUUID(), false);
                    test.assertTrue(released.accepted(), "owner claim released");
                    var taken = released.ledger().claim(key, guest.getUUID(), "", ClaimLedger.Access.OWNER_ONLY);
                    test.assertTrue(taken.accepted() && claimData.replace(taken.ledger()), "claim revoked before the effect");
                    test.assertFalse(tablet.mayActivate(owner), "former owner immediately lost admission");
                    test.runAfterDelay(8, () ->
                            test.assertTrue(Math.abs(beforeWindup - ManaData.available(owner)) < 1e-8,
                                    "claim loss refunds promptly, before original wind-up could finish"));
                    test.runAfterDelay(70, () -> {
                        try {
                            test.assertTrue(Math.abs(beforeWindup - ManaData.available(owner)) < 1e-8,
                                    "revoked cast refunded escrow");
                            test.assertValueEqual(saved, payload(test, tablet), "revoked cast leaves counter and anchor unchanged");
                        } finally {
                            clearClaim(claimData, key, owner, guest);
                            world.getServer().getPlayerList().remove(owner);
                            world.getServer().getPlayerList().remove(guest);
                        }
                        test.succeed();
                    });
                } catch (RuntimeException failure) {
                    clearClaim(claimData, key, owner, guest);
                    world.getServer().getPlayerList().remove(owner);
                    world.getServer().getPlayerList().remove(guest);
                    throw failure;
                }
            });
        } catch (RuntimeException failure) {
            world.getServer().getPlayerList().remove(owner);
            world.getServer().getPlayerList().remove(guest);
            throw failure;
        }
    }

    private static void clearClaim(SpellGroundTrial data, ClaimLedger.ClaimKey key,
            ServerPlayer owner, ServerPlayer guest) {
        var ledger = data.ledger();
        ledger.at(key).filter(claim -> claim.owner().equals(owner.getUUID()) || claim.owner().equals(guest.getUUID()))
                .ifPresent(claim -> data.replace(ledger.release(key, claim.owner(), false).ledger()));
    }

    private static String payload(GameTestHelper test, SpellTabletBlockEntity tablet) {
        return tablet.saveWithFullMetadata(test.getLevel().registryAccess()).getString(PAYLOAD);
    }

    private static ServerPlayer survival(GameTestHelper test, BlockPos local) {
        var world = test.getLevel();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "tablet" + id.toString().substring(0, 8)), false);
        var player = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        world.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        Vec3 position = Vec3.atBottomCenterOf(test.absolutePos(local));
        player.moveTo(position.x, position.y, position.z, -90, 0);
        ManaData.setForTesting(player, 5000, 5000);
        test.assertFalse(player.isCreative(), "real survival fixture");
        return player;
    }
}
