package vectorregnum.neoforge.presentation;

import java.util.Optional;
import java.util.function.Function;
import vectorregnum.neoforge.presentation.ReciprocalFineWakeGrant.Arm;
import vectorregnum.neoforge.presentation.ReciprocalFineWakePair.Kind;

/**
 * Detached one-run dev pairing configuration. It does not arm a viewer or
 * authorize a message, player, spell, transport, deployment, or persistent preference.
 */
public final class ReciprocalFineWakeDevArms {
    static final String PREFIX="VECTOR_REGNUM_RECIPROCAL_FINE_WAKE_";
    static final String CLIENT=PREFIX+"CLIENT", SERVER=PREFIX+"SERVER";
    static final String OPEN=PREFIX+"ARM_OPEN", UPDATE1=PREFIX+"ARM_UPDATE1",
            UPDATE2=PREFIX+"ARM_UPDATE2", CLOSE=PREFIX+"ARM_CLOSE";
    static final String LEGACY_UPDATE=PREFIX+"ARM_UPDATE";
    private static final Kind[] ORDER={Kind.OPEN,Kind.UPDATE,Kind.UPDATE,Kind.CLOSE};

    public enum Role { CLIENT, SERVER }

    // The only process instances are evaluated lazily once. Re-reading the
    // inherited config cannot restore an exhausted or retired one-time phase.
    private static final class ProcessArms {
        private static final Optional<ReciprocalFineWakeDevArms> CLIENT_CONFIG=parse(Role.CLIENT,System::getenv);
        private static final Optional<ReciprocalFineWakeDevArms> SERVER_CONFIG=parse(Role.SERVER,System::getenv);
    }

    private final Arm[] phases;
    private int next;

    private ReciprocalFineWakeDevArms(Arm open,Arm update1,Arm update2,Arm close) {
        phases=new Arm[]{open,update1,update2,close};
    }

    /** No file or config discovery, no packet fallback. Only the explicitly selected process role. */
    public static Optional<ReciprocalFineWakeDevArms> fromEnvironment(Role role) {
        if (role==null) return Optional.empty();
        return role==Role.CLIENT ? ProcessArms.CLIENT_CONFIG : ProcessArms.SERVER_CONFIG;
    }

    /** Package-private pure seam; never changes the live process configuration. */
    static Optional<ReciprocalFineWakeDevArms> parse(Role role,Function<String,String> environment) {
        if (role==null || environment==null) return Optional.empty();
        try {
            var required=role==Role.CLIENT ? CLIENT : SERVER;
            var forbidden=role==Role.CLIENT ? SERVER : CLIENT;
            if (!"1".equals(environment.apply(required)) || environment.apply(forbidden)!=null
                    || environment.apply(LEGACY_UPDATE)!=null) return Optional.empty();
            var open=readArm(environment.apply(OPEN));
            var update1=readArm(environment.apply(UPDATE1));
            var update2=readArm(environment.apply(UPDATE2));
            var close=readArm(environment.apply(CLOSE));
            var tags=new Arm[]{open,update1,update2,close};
            for (int i=0;i<tags.length;i++) {
                if (tags[i]==null) return Optional.empty();
                for (int j=0;j<i;j++) if (tags[i].equals(tags[j])) return Optional.empty();
            }
            return Optional.of(new ReciprocalFineWakeDevArms(open,update1,update2,close));
        } catch (SecurityException inaccessible) {
            return Optional.empty();
        }
    }

    private static Arm readArm(String value) {
        if (value==null || value.length()!=32) return null;
        for (int i=0;i<value.length();i++) {
            var c=value.charAt(i);
            if (!(c>='0' && c<='9' || c>='a' && c<='f')) return null;
        }
        long high=Long.parseUnsignedLong(value.substring(0,16),16);
        long low=Long.parseUnsignedLong(value.substring(16,32),16);
        return high==0 && low==0 ? null : new Arm(high,low);
    }

    /** Trusted metadata preparation only, not admission. Only the next phase can be seen. */
    public synchronized Optional<Arm> next(Kind phase) {
        return phase==null || next>=phases.length || phase!=ORDER[next]
                ? Optional.empty() : Optional.of(phases[next]);
    }

    /** Advance exactly once for the one locally configured matching phase/challenge. */
    public synchronized boolean consume(Kind phase,Arm expected) {
        if (expected==null || next(phase).filter(expected::equals).isEmpty()) return false;
        phases[next++]=null;
        return true;
    }

    /** Wipe all unconsumed tags, and cannot return to OPEN in this process. */
    public synchronized void retire() {
        for (int i=next;i<phases.length;i++) phases[i]=null;
        next=phases.length;
    }
}
