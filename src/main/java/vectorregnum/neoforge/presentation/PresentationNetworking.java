package vectorregnum.neoforge.presentation;

import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import vectorregnum.neoforge.editor.CircleEditorSnapshotPayload;
import vectorregnum.neoforge.ponder.PonderTracePayload;

/** Registers the presentation wire boundary on the dedicated server. */
public final class PresentationNetworking {
    private PresentationNetworking() { }

    /**
     * Registers every client-bound payload type with inert server-side handlers.
     * The physical client registers its real handlers through
     * {@link ClientPresentationRuntime#register(PayloadRegistrar)} instead.
     */
    public static void register(PayloadRegistrar registrar) {
        registrar.versioned(CircleEditorSnapshotPayload.VERSION).playToClient(
                CircleEditorSnapshotPayload.TYPE, CircleEditorSnapshotPayload.CODEC,
                PresentationNetworking::ignoreCircleSnapshot);
        registrar.playToClient(PonderTracePayload.TYPE, PonderTracePayload.CODEC,
                        PresentationNetworking::ignorePonderTrace)
                .playToClient(PresentationStartPayload.TYPE, PresentationStartPayload.CODEC,
                PresentationNetworking::ignoreStart)
                .playToClient(PresentationSignalPayload.TYPE, PresentationSignalPayload.CODEC,
                        PresentationNetworking::ignoreSignal)
                .playToClient(PresentationTracePayload.TYPE, PresentationTracePayload.CODEC,
                        PresentationNetworking::ignoreTrace)
                .playToClient(CirclePreviewPayload.TYPE, CirclePreviewPayload.CODEC,
                        PresentationNetworking::ignoreCirclePreview);
        registrar.optional().versioned(SettledImpactPayload.VERSION).playToClient(
                SettledImpactPayload.TYPE, SettledImpactPayload.CODEC, (payload, context) -> {})
                .playToClient(CastStagePayload.TYPE, CastStagePayload.CODEC, (payload, context) -> {})
                .playToClient(RitualFlowPayload.TYPE, RitualFlowPayload.CODEC, (payload, context) -> {})
                .playToClient(SpellLinkPayload.TYPE, SpellLinkPayload.CODEC, (payload, context) -> {})
                .playToClient(SpellAuraPayload.TYPE, SpellAuraPayload.CODEC, (payload, context) -> {})
                .playToClient(SpellBurstPayload.TYPE, SpellBurstPayload.CODEC, (payload, context) -> {})
                .playToClient(WorldSignPayload.TYPE, WorldSignPayload.CODEC, (payload, context) -> {});
    }

    /** Retained for callers from the pre-port lifecycle bootstrap. */
    public static void initialize() {
        // Payload registration now belongs to RegisterPayloadHandlersEvent.
    }

    private static void ignoreStart(PresentationStartPayload payload, IPayloadContext context) {
        // A server never receives its own client-bound payload.
    }

    private static void ignoreCircleSnapshot(
            CircleEditorSnapshotPayload payload, IPayloadContext context) {
        // A server never receives its own client-bound payload.
    }

    private static void ignorePonderTrace(PonderTracePayload payload, IPayloadContext context) {
        // A server never receives its own client-bound payload.
    }

    private static void ignoreSignal(PresentationSignalPayload payload, IPayloadContext context) {
        // A server never receives its own client-bound payload.
    }

    private static void ignoreTrace(PresentationTracePayload payload, IPayloadContext context) {
        // A server never receives its own client-bound payload.
    }

    private static void ignoreCirclePreview(CirclePreviewPayload payload, IPayloadContext context) {
        // A server never receives its own client-bound payload.
    }
}
