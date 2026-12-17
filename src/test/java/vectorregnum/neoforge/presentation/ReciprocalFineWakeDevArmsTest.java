package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static vectorregnum.neoforge.presentation.ReciprocalFineWakeDevArms.CLIENT;
import static vectorregnum.neoforge.presentation.ReciprocalFineWakeDevArms.CLOSE;
import static vectorregnum.neoforge.presentation.ReciprocalFineWakeDevArms.OPEN;
import static vectorregnum.neoforge.presentation.ReciprocalFineWakeDevArms.SERVER;
import static vectorregnum.neoforge.presentation.ReciprocalFineWakeDevArms.LEGACY_UPDATE;
import static vectorregnum.neoforge.presentation.ReciprocalFineWakeDevArms.UPDATE1;
import static vectorregnum.neoforge.presentation.ReciprocalFineWakeDevArms.UPDATE2;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import vectorregnum.neoforge.presentation.ReciprocalFineWakeDevArms.Role;
import vectorregnum.neoforge.presentation.ReciprocalFineWakeGrant.Arm;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePair.Kind;

class ReciprocalFineWakeDevArmsTest {
    @Test
    void separatelyProvisionedRolesAgreeExactlyAndUseEachPhaseOnce() {
        var server=arm(Role.SERVER);
        var client=arm(Role.CLIENT);
        assertTrue(client.next(Kind.UPDATE).isEmpty() && server.next(Kind.CLOSE).isEmpty());
        assertFalse(client.consume(Kind.CLOSE,new Arm(1,2)));
        Arm priorUpdate=null;
        for (var phase : List.of(Kind.OPEN,Kind.UPDATE,Kind.UPDATE,Kind.CLOSE)) {
            var tag=server.next(phase).orElseThrow();
            assertEquals(tag,client.next(phase).orElseThrow());
            assertFalse(server.consume(phase,new Arm(tag.high()^32,tag.low())));
            assertTrue(server.consume(phase,tag));
            assertTrue(client.consume(phase,tag));
            assertFalse(server.consume(phase,tag));
            if (phase==Kind.UPDATE && priorUpdate==null) {
                priorUpdate=tag;
                assertNotEquals(priorUpdate,client.next(phase).orElseThrow(),
                        "second update has its own independent tag");
                assertTrue(client.next(Kind.CLOSE).isEmpty(),"missing second result cannot skip to CLOSE");
            } else {
                assertTrue(client.next(phase).isEmpty());
            }
        }
        assertTrue(server.next(Kind.OPEN).isEmpty() && client.next(Kind.OPEN).isEmpty());
    }

    @Test
    void retirementDuringAnArmedScopeCannotResurrectAnyPhase() {
        var configured=arm(Role.CLIENT);
        var initial=configured.next(Kind.OPEN).orElseThrow();
        assertTrue(configured.consume(Kind.OPEN,initial));
        var first=configured.next(Kind.UPDATE).orElseThrow();
        // Numerical test fixture only: verifying the independently known
        // second tag cannot consume the same nominal phase ahead of time.
        var second=new Arm(0x0100000000000000L,0x3234323432343234L);
        assertFalse(configured.consume(Kind.UPDATE,second));
        assertFalse(configured.consume(Kind.CLOSE,new Arm(0,0x3412341234123412L)));
        assertTrue(configured.consume(Kind.UPDATE,first));
        var parked=configured.next(Kind.UPDATE).orElseThrow();
        assertEquals(second,parked);
        configured.retire();
        configured.retire();
        assertFalse(configured.consume(Kind.OPEN,initial));
        assertFalse(configured.consume(Kind.UPDATE,parked));
        for (var phase : Kind.values()) assertTrue(configured.next(phase).isEmpty());
        assertTrue(configured.next(null).isEmpty());
    }

    @Test
    void goodTagsAloneOrWrongOrMixedProcessRoleNeverArms() {
        var environment=configuration();
        assertTrue(ReciprocalFineWakeDevArms.parse(Role.CLIENT,environment::get).isEmpty());
        for (var invalid : List.of("","0","true","1 ","01")) {
            environment.put(CLIENT,invalid);
            assertTrue(ReciprocalFineWakeDevArms.parse(Role.CLIENT,environment::get).isEmpty());
        }
        environment.put(CLIENT,"1");
        assertTrue(ReciprocalFineWakeDevArms.parse(Role.SERVER,environment::get).isEmpty());
        environment.put(SERVER,"1");
        assertTrue(ReciprocalFineWakeDevArms.parse(Role.CLIENT,environment::get).isEmpty());
        assertTrue(ReciprocalFineWakeDevArms.parse(Role.SERVER,environment::get).isEmpty());
        environment.put(SERVER,"");
        assertTrue(ReciprocalFineWakeDevArms.parse(Role.CLIENT,environment::get).isEmpty(),
                "even an empty opposite-role variable is mixed provisioning");
        environment.remove(SERVER);
        environment.put(LEGACY_UPDATE,"");
        assertTrue(ReciprocalFineWakeDevArms.parse(Role.CLIENT,environment::get).isEmpty(),
                "legacy single update variable is mixed provisioning even when empty");
        assertTrue(ReciprocalFineWakeDevArms.parse(Role.CLIENT,name->{ throw new SecurityException(); }).isEmpty());
    }

    @Test
    void rejectIncompleteDuplicateZeroInvalidCaseAndUnboundedText() {
        for (var variable : List.of(OPEN,UPDATE1,UPDATE2,CLOSE)) {
            var environment=configuration();
            environment.put(CLIENT,"1");
            environment.remove(variable);
            assertTrue(ReciprocalFineWakeDevArms.parse(Role.CLIENT,environment::get).isEmpty());
        }
        for (var malformed : List.of("","0".repeat(32),"a".repeat(31),"a".repeat(33),"z".repeat(32),
                "A".repeat(32)," "+ "a".repeat(31),"Ｆ".repeat(32), "b".repeat(3000))) {
            var environment=configuration();
            environment.put(SERVER,"1");
            environment.put(OPEN,malformed);
            assertTrue(ReciprocalFineWakeDevArms.parse(Role.SERVER,environment::get).isEmpty());
        }
        var duplicate=configuration();
        duplicate.put(SERVER,"1");
        duplicate.put(CLOSE,duplicate.get(UPDATE2));
        assertTrue(ReciprocalFineWakeDevArms.parse(Role.SERVER,duplicate::get).isEmpty());
    }

    private static ReciprocalFineWakeDevArms arm(Role role) {
        var environment=configuration();
        environment.put(role==Role.CLIENT ? CLIENT : SERVER,"1");
        return ReciprocalFineWakeDevArms.parse(role,environment::get).orElseThrow();
    }

    private static Map<String,String> configuration() {
        var values=new HashMap<String,String>();
        values.put(OPEN,"80000000000000012341234123412341");
        values.put(UPDATE1,"f0000000000000002341234123412341");
        values.put(UPDATE2,"01000000000000003234323432343234");
        values.put(CLOSE,"00000000000000003412341234123412");
        return values;
    }
}
