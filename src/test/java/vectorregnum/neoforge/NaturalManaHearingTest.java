package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.HashSet;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.AmbientManaField;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.NaturalManaHearing.Bearing;
import vectorregnum.neoforge.NaturalManaHearing.Cue;

final class NaturalManaHearingTest {
    @Test
    void distinctDeterministicObservationTimesNeverDescendIntoRapidAudio() {
        var delays=new HashSet<Long>();
        for (int i=-1500;i<1500;i++) {
            long delay=NaturalManaHearing.interval(i);
            assertEquals(delay,NaturalManaHearing.interval(i));
            assertTrue(delay>=1120 && delay<=1900);
            delays.add(delay);
        }
        assertTrue(delays.size()>500,"listeners and successive probes do not all share the same delay");
    }

    @Test
    void equipmentIndependentApprovalStillNeedsAGenuinelyMovingConnectedBroadSection() {
        var broad=new AmbientManaField.Sample(.95,new Vector3(.20,0,0));
        var staticDense=new AmbientManaField.Sample(1,Vector3.ZERO);
        var eye=new Vec3(0,2,0);
        var reads=new AtomicInteger();
        int cue=NaturalManaHearing.qualifyingStrength(point->{
            reads.incrementAndGet();
            return Optional.of(broad);
        },eye,Bearing.EAST);
        assertTrue(cue>=1 && cue<=15,"dense but slower broad aligned current may qualify");
        assertEquals(25,reads.get(),"the authorized survey never reaches more than 25 points");
        assertEquals(0,NaturalManaHearing.qualifyingStrength(
                p->Optional.of(staticDense),eye,Bearing.EAST),"static dense field silent");
        assertEquals(0,NaturalManaHearing.qualifyingStrength(
                p->Math.abs(p.z)<1 ? Optional.of(broad) : Optional.empty(),eye,Bearing.EAST),
                "denied/nonobserved cells cannot widen a narrow lane");
        assertEquals(0,NaturalManaHearing.qualifyingStrength(
                p->Math.abs(p.z)<.1 && Math.abs(p.y-eye.y)<.1 ? Optional.empty() : Optional.of(broad),
                eye,Bearing.EAST),"a masked center never chooses surrounding hidden current");
        var back=new AmbientManaField.Sample(.95,new Vector3(-.20,0,0));
        assertEquals(0,NaturalManaHearing.qualifyingStrength(
                p->Optional.of(p.z>0 ? back : broad),eye,Bearing.EAST),"opposed area is not usable coherent flux");
    }

    @Test
    void optionalWireIsTinyAndRejectsExtraDataOrMalformedDirectionBounds() {
        var intended=new Cue(Level.NETHER.location(),new BlockPos(-117,81,28),893,Bearing.WEST,8);
        var valid=buf();
        try {
            Cue.CODEC.encode(valid,intended);
            assertTrue(valid.readableBytes()<40);
            assertEquals(intended,Cue.CODEC.decode(valid));
            assertEquals(0,valid.readableBytes());
        } finally { valid.release(); }

        for (int packed : new int[]{0,0x10,0x40,0xff}) {
            var invalid=buf();
            try {
                invalid.writeUtf("minecraft:overworld");
                invalid.writeBlockPos(BlockPos.ZERO);
                invalid.writeVarLong(1);
                invalid.writeByte(packed);
                assertThrows(DecoderException.class,()->Cue.CODEC.decode(invalid));
            } finally { invalid.release(); }
        }

        var extra=buf();
        try {
            Cue.CODEC.encode(extra,intended);
            extra.writeByte(0);
            assertThrows(DecoderException.class,()->Cue.CODEC.decode(extra));
        } finally { extra.release(); }
        assertThrows(IllegalArgumentException.class,
                ()->new Cue(Level.OVERWORLD.location(),BlockPos.ZERO,-1,Bearing.NORTH,1));
    }

    private static RegistryFriendlyByteBuf buf() {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
    }
}
