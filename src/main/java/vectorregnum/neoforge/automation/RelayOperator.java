package vectorregnum.neoforge.automation;

import com.mojang.authlib.GameProfile;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.LooseMana;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.PlayerAttachmentContent;
import vectorregnum.neoforge.progression.ManaAffinity;

/**
 * Stands in for the owner of a relay that has its own mana source, so the relay works while the
 * owner is offline or elsewhere. It never enters the world or the player list.
 *
 * <p>Its profile is the owner's, so operator level, spawn protection, team and PvP rules are the
 * owner's. Its entity ID belongs to the relay, so the owner's mana, escrow and cast limits are never
 * touched. Every unit it spends comes from the relay's purse and linked source.</p>
 */
public final class RelayOperator extends FakePlayer {
    private static final EntityDimensions DIMENSIONS = EntityDimensions.fixed(.2F, .2F).withEyeHeight(.1F);
    private static final Map<UUID, RelayOperator> LIVE = new HashMap<>();

    private final AutomationRelayBlockEntity relay;
    private final BlockPos pos;
    /** The most mana one spell can take through a relay. */
    public static final double PURSE = 5_000;
    private final UUID ownerId;
    private String fundingProblem = "";

    RelayOperator(ServerLevel world, AutomationRelayBlockEntity relay, UUID ownerId, String ownerName,
            String naturalElement, ManaAffinity channel) {
        super(world, new GameProfile(ownerId, ownerName));
        this.relay = relay;
        this.pos = relay.getBlockPos().immutable();
        this.ownerId = ownerId;
        setUUID(id(world, pos));
        // Installed spells act upward from the top of the relay.
        moveTo(pos.getX() + .5, pos.getY() + 1.0, pos.getZ() + .5, 0, -90);
        setData(PlayerAttachmentContent.MANA_CAPACITY, PURSE);
        setData(PlayerAttachmentContent.MANA, 0.0);
        setData(PlayerAttachmentContent.NATURAL_ELEMENT, naturalElement);
        ManaData.setChannelAffinity(this, channel);
        LIVE.put(getUUID(), this);
    }

    /** Stable for a position, so a purse and a running effect find their relay again after a restart. */
    static UUID id(ServerLevel world, BlockPos pos) {
        return UUID.nameUUIDFromBytes(("vector_regnum:relay:" + world.dimension().location() + ':' + pos.asLong())
                .getBytes(StandardCharsets.UTF_8));
    }

    /** The operator of a loaded relay that still belongs to the same owner. */
    public static RelayOperator find(MinecraftServer server, UUID id) {
        var operator = LIVE.get(id);
        return operator != null && operator.getServer() == server && operator.relay.employs(operator) ? operator : null;
    }

    /** The player responsible for a cast: the relay's owner for an operator, otherwise the caster. */
    public static UUID principal(ServerPlayer caster) {
        return caster instanceof RelayOperator operator ? operator.ownerId : caster.getUUID();
    }

    static void clear() { LIVE.clear(); }

    void retire() { LIVE.remove(getUUID(), this); }

    boolean serves(AutomationRelayBlockEntity candidate) { return relay == candidate; }

    UUID ownerId() { return ownerId; }

    String fundingProblem() { return fundingProblem; }

    /** Moves exactly enough into this operator's hands, topping the purse up from the linked source. */
    public boolean fund(double required) {
        double missing = required - ManaData.available(this);
        if (missing <= 0) return true;
        if (CastingResourceService.reservedMana(getUUID()) + required > PURSE) {
            fundingProblem = "spell costs more than a relay can hold";
            return false;
        }
        var purses = RelayPurses.get(serverLevel());
        double shortfall = missing - purses.balance(pos);
        if (shortfall > 1.0e-9) {
            fundingProblem = relay.drawSupply(this, shortfall);
            if (!fundingProblem.isEmpty()) return false;
        }
        double moved = Math.min(missing, purses.balance(pos));
        purses.take(pos, moved);
        ManaData.tryCreditExact(this, moved);
        fundingProblem = "";
        return true;
    }

    /** After a cast settles, keep any refund in the relay's purse, or spill it if the relay is gone. */
    void putAway() {
        double left = ManaData.available(this);
        ManaData.drain(this);
        var world = serverLevel();
        var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null || chunk.getBlockState(pos).is(AutomationContent.automationRelay())) {
            RelayPurses.get(world).add(pos, left);
        } else {
            RelayPurses.get(world).add(pos, 0);
            LooseMana.get(world).spill(position(), left);
        }
    }

    Vec3 castOrigin() { return Vec3.atCenterOf(pos).add(0, .55, 0); }

    @Override
    public EntityDimensions getDefaultDimensions(Pose pose) { return DIMENSIONS; }
}
