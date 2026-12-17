package vectorregnum.neoforge.presentation;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.net.InetSocketAddress;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import vectorregnum.neoforge.ManaGogglesSight;
import vectorregnum.neoforge.VectorRegnumContent;

/** Short-lived, client-only display of the server-approved local ambient mana lattice. */
public final class ClientAmbientManaSight {
    private static final long MAX_AGE = 32;
    private static final long REBAKE = 4;
    private static final double EYE_REBAKE = .45 * .45;
    private static final double CLEARANCE = .76;
    private static final double MAX_CLIP_DISTANCE = 36;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 EAST = new Vec3(1, 0, 0);
    private static Seen seen;
    private static Bake bake;
    private static GoggleLensTreatment.Epoch lens;
    private static boolean initialized;
    private static final PairedFineInstallPolicy pairedOrder = new PairedFineInstallPolicy();
    private static PairedFineRequest pairedRequest;
    private static PairedSeen pairedSeen;
    private static ClientReciprocalFineWake pairedWake;

    private static final boolean DEV_FINE_WAKE = "1".equals(System.getenv("VECTOR_REGNUM_VISUAL_CHECK"))
            && "1".equals(System.getenv("VECTOR_REGNUM_RECIPROCAL_FINE_WAKE_CHECK"))
            && "1".equals(System.getenv("VECTOR_REGNUM_RECIPROCAL_FINE_WAKE_CLIENT"));
    private static DevWakeRun devWake;
    private static boolean devWakeStarted;

    /** One process-provisioned solo dev run, never established by either received packet. */
    private static final class DevWakeRun {
        final ReciprocalFineWakeDevArms arms;
        final ClientLevel world;
        final LocalPlayer wearer;
        final ClientPacketListener source;
        final ItemStack equipment;
        boolean fineBound, retired;
        int bootstrapCycles;
        PairedFineRequest request;
        ReciprocalFineWakePair.Kind pendingKind;
        ReciprocalFineWakePayload.Frame pendingFrame;

        DevWakeRun(Minecraft client, ClientPacketListener source, ReciprocalFineWakeDevArms arms) {
            this.arms = arms;
            this.world = client.level;
            this.wearer = client.player;
            this.source = source;
            this.equipment = wearer.getItemBySlot(EquipmentSlot.HEAD);
        }

        boolean current(Minecraft client) {
            return !retired && devEndpoint(client, source) && client.level == world
                    && client.player == wearer && wearer.getItemBySlot(EquipmentSlot.HEAD) == equipment;
        }
    }

    /** An exact local request. Only the future authenticated owner receiver may correlate its independent permit to it. */
    static final class PairedFineRequest {
        private final ClientPacketListener source;
        private final ItemStack equipment;
        private Seen view;
        private long expectedAt = -1;

        private PairedFineRequest(ClientPacketListener source, Seen view) {
            this.source = source;
            this.view = view;
            equipment = view.wearer.getItemBySlot(EquipmentSlot.HEAD);
        }

        private boolean owns(Minecraft client, ClientPacketListener connection, Seen current) {
            return source == connection && client.getConnection() == source && current == view
                    && client.level == view.level && client.player == view.wearer && !view.wearer.isCreative()
                    && view.wearer.getItemBySlot(EquipmentSlot.HEAD) == equipment;
        }
    }

    private record PairedSeen(Seen exact, ClientReciprocalFineWake.Anchor anchor) {}

    private record Seen(ClientLevel level, LocalPlayer wearer, long birth, ManaGogglesSight.Snapshot packet,
                        AmbientManaFlowGrid.Fidelity fidelity, AmbientManaFlowGrid grid) {}
    private record Bake(AmbientManaFlowGrid grid, long tick, Vec3 eye, Vec3 aim, int cap,
                        List<AmbientManaFlowGrid.Line> paths) {}

    private ClientAmbientManaSight() {}

    public static void initialize() {
        if (initialized) return;
        initialized = true;
        NeoForge.EVENT_BUS.addListener(ClientAmbientManaSight::renderWorld);
        NeoForge.EVENT_BUS.addListener(ClientAmbientManaSight::renderLens);
        NeoForge.EVENT_BUS.addListener(ClientAmbientManaSight::renderHud);
        NeoForge.EVENT_BUS.addListener(ClientAmbientManaSight::logout);
        NeoForge.EVENT_BUS.addListener(ClientAmbientManaSight::tickAudio);
    }

    /** Called on the client main thread; an update replaces the whole previous lattice. */
    public static void handle(ManaGogglesSight.Snapshot payload) {
        Minecraft client = Minecraft.getInstance();
        var level = client.level;
        var player = client.player;
        if (level == null || player == null || player.level() != level || !wearing(player)) {
            clear();
            return;
        }
        if (!level.dimension().location().equals(payload.dimension())) {
            if (seen != null && seen.level != level) clear();
            return;
        }
        if (payload.clear()) {
            clear();
            return;
        }
        var next = validatedSnapshot(level, player, payload);
        if (next == null) return;
        // The ordinary frame never carries a private wake or independent
        // approval, even if it is byte-identical to the current Fine frame.
        var run = devWake;
        boolean fine = next.fidelity == AmbientManaFlowGrid.Fidelity.FINE;
        if (run != null && !run.retired && (!run.current(client)
                || (run.fineBound && (!fine || run.pendingFrame != null)))) retireDevWake();

        if (run != null && run.current(client) && run.fineBound && fine
                && run.request != null && run.request == pairedRequest) {
            // Same live wearer and activation, between grants only. Keep
            // order but drop every previously rendered accent and bind the
            // next standalone approval to this actual newly accepted base.
            clearPairedProjection();
            publishSnapshot(next);
            run.request.view = next;
            return;
        }
        pairedOrder.ordinaryReplacement(fine);
        clearPairedReading();
        publishSnapshot(next);
        if (run != null && run.current(client) && fine) run.fineBound = true;
    }

    private static Seen validatedSnapshot(ClientLevel level, LocalPlayer player, ManaGogglesSight.Snapshot payload) {
        if (payload.clear() || player.level() != level || !wearing(player)
                || !level.dimension().location().equals(payload.dimension())) return null;
        var fidelity = AmbientManaFlowGrid.Fidelity.valueOf(payload.mode().name());
        if (payload.cells().size() != fidelity.cellCount() || payload.mode().spacing() != fidelity.spacing
                || payload.mode().verticalSpacing() != fidelity.verticalSpacing
                || payload.mode().width() != fidelity.width || payload.mode().height() != fidelity.height
                || !atListener(player, payload, fidelity)
                || !fidelity.sameGaze(payload.look(), player.getViewVector(1))) return null;

        AmbientManaFlowGrid grid;
        if (seen != null && seen.wearer == player && seen.level == level && seen.packet.equals(payload)) {
            grid = seen.grid;
        } else {
            var points = new AmbientManaFlowGrid.Sample[fidelity.cellCount()];
            for (int i = 0; i < points.length; i++) {
                var cell = payload.cells().get(i);
                if (cell.visible()) points[i] = new AmbientManaFlowGrid.Sample(cell.density(), cell.flow());
            }
            grid = new AmbientManaFlowGrid(Vec3.atCenterOf(payload.origin()), fidelity, points);
        }
        return new Seen(level, player, level.getGameTime(), payload, fidelity, grid);
    }

    private static void publishSnapshot(Seen next) {
        if (seen == null || seen.grid != next.grid) bake = null;
        lens = GoggleLensTreatment.accept(lens, next.level, next.wearer, next.birth);
        seen = next;
    }

    /**
     * For a future explicit owner-private initiator, never the ordinary G
     * packet handler. This local request alone cannot authorize any frame.
     */
    static PairedFineRequest requestPrivateFine(ClientPacketListener source) {
        var client = Minecraft.getInstance();
        if (!pairedConnection(client, source) || pairedRequest != null || !pairedOrder.canRequest()) return null;
        var view = current(client);
        if (view == null || view.fidelity != AmbientManaFlowGrid.Fidelity.FINE || view.wearer.isCreative()) return null;
        var request = new PairedFineRequest(source, view);
        if (!pairedOrder.begin(source, request)) return null;
        pairedRequest = request;
        return request;
    }

    /**
     * The future receiver must independently authenticate the exact expected
     * phase/frame for this fresh local request. Never copy these from the pair
     * being installed; its content key is correlation only.
     */
    static boolean expectPrivateFine(ClientPacketListener source, PairedFineRequest request,
            ReciprocalFineWakePair.Kind phase, ReciprocalFineWakePayload.Frame independentlyApproved) {
        var client = Minecraft.getInstance();
        if (!currentRequest(client, source, request) || !pairedOrder.expect(request, phase, independentlyApproved))
            return false;
        request.expectedAt = request.view.level.getGameTime();
        return true;
    }

    /** Inert until explicitly wired to an independently armed, negotiated private receiver. */
    static boolean installPrivateFine(ClientPacketListener source, PairedFineRequest request, ReciprocalFineWakePair pair) {
        var client = Minecraft.getInstance();
        if (pair == null || !currentRequest(client, source, request)
                || !pairedOrder.matches(request, pair.kind(), pair.frame())) return false;
        if (ClientReciprocalFineWake.frameAge(request.view.level.getGameTime(), request.expectedAt)
                >= ClientReciprocalFineWake.MAX_FRAME_AGE) {
            discardPair();
            return false;
        }
        if (pair.kind() == ReciprocalFineWakePair.Kind.CLOSE) {
            if (pair.fine().isPresent() || pair.wake().isPresent() || !pairedOrder.install(request, pair.kind(), pair.frame()))
                return false;
            discardPair();
            return true; // Close the optional projection, not the ordinary goggles reading.
        }

        var envelopeFine = pair.fine().orElse(null);
        var wake = pair.wake().orElse(null);
        if (envelopeFine == null || wake == null || wake.clear() || !wake.frame().equals(pair.frame())) return false;
        var next = validatedSnapshot(request.view.level, request.view.wearer, envelopeFine);
        if (next == null || next.fidelity != AmbientManaFlowGrid.Fidelity.FINE) return false;
        var anchor = new ClientReciprocalFineWake.Anchor(next.level, next.wearer, source, request.equipment,
                next.packet, pair.frame(), next.birth);
        var exact = new PairedSeen(next, anchor);
        var renderer = pairedWake == null ? new ClientReciprocalFineWake() : pairedWake;
        if (!renderer.accept(client, anchor, wake)) return false;
        if (!pairedOrder.install(request, pair.kind(), pair.frame())) {
            renderer.clear();
            return false;
        }
        // No listeners, new packets or extension callbacks between these assignments.
        publishSnapshot(next);
        request.view = next;
        request.expectedAt = -1;
        pairedWake = renderer;
        pairedSeen = exact;
        return true;
    }

    /** The future local control path must call this before requesting G off/on or a fidelity change. */
    static void invalidatePrivateFineBeforeControl(ClientPacketListener source) {
        var client = Minecraft.getInstance();
        if (client.isSameThread() && source != null && client.getConnection() == source) discardPair();
    }

    /**
     * Observer only. Called before the existing local action is sent, never
     * changes its routing. The normal setup may cycle to Fine once; after
     * the first accepted ordinary Fine, any control closes the one-shot run.
     */
    public static void devFineWakeBeforeGogglesAction(ClientPacketListener source, ManaGogglesSight.Action action) {
        if (!DEV_FINE_WAKE || action == null) return;
        var client = Minecraft.getInstance();
        if (!client.isSameThread()) return;
        var run = devWake;
        if (run == null) {
            if (devWakeStarted || action != ManaGogglesSight.Action.TOGGLE || !devEndpoint(client, source)) return;
            devWakeStarted = true;
            ReciprocalFineWakeDevArms.fromEnvironment(ReciprocalFineWakeDevArms.Role.CLIENT)
                    .ifPresent(arms -> devWake = new DevWakeRun(client, source, arms));
            invalidatePrivateFineBeforeControl(source);
            return;
        }
        if (run.retired) return;
        if (source != run.source || !run.current(client) || run.fineBound || action != ManaGogglesSight.Action.CYCLE
                || run.bootstrapCycles >= 2 || current(client) == null) {
            retireDevWake();
            return;
        }
        run.bootstrapCycles++;
        invalidatePrivateFineBeforeControl(source);
    }

    /** Only the negotiated, physical client registrar will invoke this on the main thread. */
    public static void receivePrivateFineWakeGrant(ClientPacketListener source, ReciprocalFineWakeGrant grant) {
        if (!DEV_FINE_WAKE || grant == null) return;
        var client = Minecraft.getInstance();
        var run = currentDevWake(client);
        if (run == null || source != run.source || !run.fineBound || run.pendingFrame != null) return;
        var independent = run.arms.next(grant.phase()).orElse(null);
        if (independent == null || !grant.matchesArm(independent, grant.phase())) return;

        var request = run.request;
        if (grant.phase() == ReciprocalFineWakePair.Kind.OPEN && request == null) request = requestPrivateFine(source);
        if (request == null || !expectPrivateFine(source, request, grant.phase(), grant.expected())
                || !run.arms.consume(grant.phase(), independent)) {
            retireDevWake();
            return;
        }
        run.request = request;
        run.pendingKind = grant.phase();
        run.pendingFrame = grant.expected();
    }

    /** Pair may use only the immediately pending exact matched, once-consumed independent Grant. */
    public static void receivePrivateFineWakePair(ClientPacketListener source, ReciprocalFineWakePair pair) {
        if (!DEV_FINE_WAKE || pair == null) return;
        var client = Minecraft.getInstance();
        var run = currentDevWake(client);
        if (run == null || source != run.source || !run.fineBound
                || run.pendingFrame == null || run.pendingKind != pair.kind()
                || !run.pendingFrame.equals(pair.frame())) return;
        if (!installPrivateFine(source, run.request, pair) || pair.kind() == ReciprocalFineWakePair.Kind.CLOSE) {
            retireDevWake();
            return;
        }
        run.pendingKind = null;
        run.pendingFrame = null;
    }

    private static boolean devEndpoint(Minecraft client, ClientPacketListener source) {
        return DEV_FINE_WAKE && pairedConnection(client, source)
                && client.level != null && client.player != null && client.player.level() == client.level
                && client.level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)
                && wearing(client.player) && !client.player.isCreative()
                && source.getConnection().getRemoteAddress() instanceof InetSocketAddress remote
                && remote.getPort() == 25575 && remote.getAddress() != null
                && "127.0.0.1".equals(remote.getAddress().getHostAddress());
    }

    private static DevWakeRun currentDevWake(Minecraft client) {
        if (!client.isSameThread()) return null;
        var run = devWake;
        if (run != null && (!run.current(client) || (run.pendingFrame != null
                && (run.request == null || ClientReciprocalFineWake.frameAge(run.world.getGameTime(),
                        run.request.expectedAt) >= ClientReciprocalFineWake.MAX_FRAME_AGE)))) retireDevWake();
        return devWake;
    }

    private static void retireDevWake() {
        var old = devWake;
        if (old == null || old.retired) return;
        old.arms.retire();
        old.retired = true;
        old.request = null;
        old.pendingKind = null;
        old.pendingFrame = null;
        discardPair();
        // The process's one attempt is consumed; no strong reference to stale local state.
        devWake = null;
    }

    private static boolean pairedConnection(Minecraft client, ClientPacketListener source) {
        // Both versioned PLAY routes must be in the retained negotiation;
        // an ad-hoc c:register announcement does not arm this witness.
        return client.isSameThread() && source != null && client.getConnection() == source
                && ReciprocalFineWakeChannels.exactlyNegotiated(source.getConnection());
    }

    private static boolean currentRequest(Minecraft client, ClientPacketListener source, PairedFineRequest request) {
        return pairedConnection(client, source) && request != null && request == pairedRequest
                && request.owns(client, source, current(client));
    }

    private static void discardPair() {
        pairedOrder.requireFreshFine();
        clearPairedReading();
    }

    private static void clearPairedReading() {
        pairedRequest = null;
        clearPairedProjection();
    }

    private static void clearPairedProjection() {
        pairedSeen = null;
        if (pairedWake != null) pairedWake.clear();
    }

    /** Exact current view, not just a client head-slot item, for natural audio de-duplication. */
    public static boolean hasActiveSample() {
        return current(Minecraft.getInstance()) != null;
    }

    private static boolean wearing(LocalPlayer player) {
        return player.isAlive() && !player.isSpectator()
                && player.getItemBySlot(EquipmentSlot.HEAD).is(VectorRegnumContent.MANA_GOGGLES.get());
    }

    private static boolean atListener(LocalPlayer player, ManaGogglesSight.Snapshot payload,
                                      AmbientManaFlowGrid.Fidelity fidelity) {
        double radius = switch (fidelity) {
            case COARSE -> 2.5;
            case MIDDLE -> 1.9;
            case FINE -> 1.5;
        };
        return player.position().distanceToSqr(Vec3.atCenterOf(payload.listener())) <= radius * radius;
    }

    private static Seen current(Minecraft client) {
        if (devWake != null) currentDevWake(client);
        Seen view = seen;
        if (view == null) {
            if (lens != null && (client.level == null || client.player == null || !wearing(client.player)
                    || !lens.belongsTo(client.level, client.player, client.level.getGameTime()))) lens = null;
            return null;
        }
        if (client.level != view.level || client.player != view.wearer || view.wearer.level() != view.level
                || !wearing(view.wearer) || view.level.getGameTime() < view.birth) {
            clear();
            return null;
        }
        if (!atListener(view.wearer, view.packet, view.fidelity)
                || view.level.getGameTime() - view.birth > MAX_AGE) {
            // Temporarily no safe sample to show. Do not play another onset
            // when this same wearer receives the replacement authorization.
            clearReading();
            return null;
        }
        if (!view.fidelity.sameGaze(view.packet.look(), view.wearer.getViewVector(1))) {
            // A snooping focus never drags the old lattice around with the cursor. Coarse
            // deliberately keeps its whole approved local area through the same turn.
            bake = null;
            AmbientManaAudio.clear();
            if (pairedRequest != null) {
                retireDevWake();
                discardPair();
            }
            return null;
        }
        if (pairedRequest != null && !pairedRequest.owns(client, client.getConnection(), view)) {
            retireDevWake();
            discardPair();
        }
        return view;
    }

    private static void logout(ClientPlayerNetworkEvent.LoggingOut ignored) {
        clear();
        AmbientManaAudio.reset();
    }

    public static void clear() {
        lens = null;
        clearReading();
    }

    private static void clearReading() {
        retireDevWake();
        discardPair();
        seen = null;
        bake = null;
        AmbientManaAudio.clear();
    }

    private static void tickAudio(ClientTickEvent.Post ignored) {
        var view = current(Minecraft.getInstance());
        if (view == null) return;
        Vec3 eye = view.wearer.getEyePosition();
        Vec3 aim = view.wearer.getViewVector(1);
        // Audio does not get the old wide context or a hidden contour through a wall.
        // Same approved cells, angle and endpoint clips as the local view.
        AmbientManaAudio.tick(view.level, view.wearer, view.grid, view.fidelity.spacing,
                (a, b) -> supported(view, eye, aim, a, b)
                        && open(view, a, b) && open(view, eye, a) && open(view, eye, b));
    }

    private static void renderWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft client = Minecraft.getInstance();
        Seen view = current(client);
        if (view == null) return;
        var settings = ClientPresentationRuntime.accessibility();
        boolean soft = settings.reducedMotion() || settings.photosensitive()
                || settings.effectiveParticleDensity() < .25;
        int cap = soft ? 7 : settings.effectiveParticleDensity() < .7 ? 11 : AmbientManaFlowGrid.MAX_LINES;
        double opacity = soft ? .65 : 1;
        Vec3 eye = view.wearer.getEyePosition();
        Vec3 aim = view.wearer.getViewVector(1);
        if (view.fidelity == AmbientManaFlowGrid.Fidelity.FINE) {
            renderFine(client, event, view, eye, aim, FineManaGlyphs.drawCap(settings.effectiveParticleDensity(), soft),
                    opacity);
            var privateView = pairedSeen;
            if (privateView != null && privateView.exact == view) {
                if (ClientReciprocalFineWake.frameAge(view.level.getGameTime(), view.birth)
                        >= ClientReciprocalFineWake.MAX_FRAME_AGE) {
                    clearPairedProjection();
                } else pairedWake.render(client, privateView.anchor, event);
            }
            return;
        }
        long clock = view.level.getGameTime();
        if (bake == null || bake.grid != view.grid || bake.cap != cap || clock - bake.tick >= REBAKE
                || eye.distanceToSqr(bake.eye) >= EYE_REBAKE
                || view.fidelity != AmbientManaFlowGrid.Fidelity.COARSE && aim.dot(bake.aim) < .9985) {
            bake = new Bake(view.grid, clock, eye, aim, cap, view.grid.trace(eye, cap,
                    (a, b) -> supported(view, eye, aim, a, b)
                            && open(view, a, b) && open(view, eye, a.lerp(b, .5))));
        }
        if (bake.paths.isEmpty()) return;
        Vec3 camera = event.getCamera().getPosition();
        var type = RenderType.debugQuads(); // normal scene depth; no highlights through solids
        var buffers = client.renderBuffers().bufferSource();
        var out = buffers.getBuffer(type);
        var pose = event.getPoseStack().last().pose();
        int budget = AmbientManaFlowGrid.MAX_SEGMENTS;
        for (var path : bake.paths) {
            var nodes = path.nodes();
            for (int i = 1; i < nodes.size() && budget > 0; i++, budget--) {
                var a = nodes.get(i - 1);
                var b = nodes.get(i);
                double distance2 = AmbientManaFlowGrid.distanceToSegmentSquared(camera, a.position(), b.position());
                if (distance2 >= view.fidelity.radius * view.fidelity.radius || distance2 <= CLEARANCE * CLEARANCE
                        || !supported(view, eye, aim, a.position(), b.position())) continue;
                // Keep cached integration responsive to newly placed walls or lost chunks.
                // The render's depth test also hides geometry behind visible solid scene geometry.
                if (!open(view, a.position(), b.position())) continue;
                double fade = Math.clamp((Math.sqrt(distance2) - CLEARANCE) / .55, 0, 1);
                draw(out, pose, camera, a, b, fade * opacity,
                        i == 1, i == nodes.size() - 1, view.fidelity);
            }
        }
        buffers.endBatch(type);
    }

    private static void renderFine(Minecraft client, RenderLevelStageEvent event, Seen view, Vec3 eye,
            Vec3 aim, int cap, double opacity) {
        var candidates = FineManaGlyphs.candidates(view.packet, eye, aim);
        if (candidates.isEmpty()) return;
        Vec3 camera = event.getCamera().getPosition();
        var type = RenderType.debugQuads();
        var buffers = client.renderBuffers().bufferSource();
        var pose = event.getPoseStack().last().pose();
        VertexConsumer out = null;
        int drawn = 0;
        for (var glyph : candidates) {
            if (drawn >= cap) break;
            double distance2 = AmbientManaFlowGrid.distanceToSegmentSquared(camera, glyph.tail(), glyph.tip());
            if (distance2 <= CLEARANCE * CLEARANCE || distance2 >= view.fidelity.radius * view.fidelity.radius
                    || !openFineVoxel(view, eye, glyph)) continue;
            double fade = Math.clamp((Math.sqrt(distance2) - CLEARANCE) / .55, 0, 1);
            if (out == null) out = buffers.getBuffer(type);
            drawFine(out, pose, camera, glyph, opacity * fade);
            drawn++;
        }
        if (out != null) buffers.endBatch(type);
    }

    private static boolean openFineVoxel(Seen view, Vec3 eye, FineManaGlyphs.Needle glyph) {
        // Fringes and exact rays are rechecked at draw time; no recently changed
        // barrier can leave a stale needle or make the already-loaded code fetch a chunk.
        if (!open(view, eye, glyph.center()) || !open(view, eye, glyph.tail())
                || !open(view, eye, glyph.tip()) || !open(view, glyph.tail(), glyph.tip())) return false;
        var pos = glyph.voxel();
        var level = view.level;
        var chunk = level.getChunkSource().getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.FULL, false);
        return chunk != null && chunk.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    private static void drawFine(VertexConsumer out, Matrix4f pose, Vec3 camera, FineManaGlyphs.Needle glyph,
            double opacity) {
        double intensity = opacity * (.68 + .32 * Math.sqrt(glyph.strength()));
        double density = glyph.density();
        var dark = new Ink(56, 30, 70, (int) (242 * intensity));
        var tail = new Ink(135, 102, 168, (int) (206 * intensity));
        var body = new Ink((int) (206 + 36 * density), (int) (175 + 57 * density), (int) (231 - 24 * density),
                (int) (242 * intensity));
        var sunward = new Ink(255, (int) (226 + 20 * density), (int) (255 - 33 * density), (int) (251 * intensity));
        Vec3 tip = glyph.tip().subtract(camera);
        for (int edge = 0; edge < 4; edge++) {
            int next = (edge + 1) % 4;
            put(out, pose, glyph.stem(edge, false).subtract(camera), tail);
            put(out, pose, glyph.stem(next, false).subtract(camera), dark);
            put(out, pose, glyph.stem(next, true).subtract(camera), dark);
            put(out, pose, glyph.stem(edge, true).subtract(camera), body);

            // Split each triangular head facet into two touching faces. The
            // bright center and plum creases survive daylight without coplanar
            // outlines, additive glow, motion or overlaying the screen.
            Vec3 a = glyph.fin(edge).subtract(camera);
            Vec3 b = glyph.fin(next).subtract(camera);
            Vec3 split = a.lerp(b, .5);
            put(out, pose, a, dark);
            put(out, pose, split, body);
            put(out, pose, tip, sunward);
            put(out, pose, tip, sunward);
            put(out, pose, split, body);
            put(out, pose, b, dark);
            put(out, pose, tip, sunward);
            put(out, pose, tip, sunward);
        }
    }

    private static boolean supported(Seen view, Vec3 eye, Vec3 aim, Vec3 a, Vec3 b) {
        // The focus cone and distance sphere are convex. A pair of authorized endpoints
        // certifies the entire geometric segment with respect to both active bearings.
        return view.fidelity.supports(eye, aim, a) && view.fidelity.supports(eye, aim, b)
                && view.fidelity.supports(eye, view.packet.look(), a)
                && view.fidelity.supports(eye, view.packet.look(), b);
    }

    private static boolean open(Seen view, Vec3 from, Vec3 to) {
        BlockPos a = BlockPos.containing(from), b = BlockPos.containing(to);
        var level = view.level;
        if (from.distanceToSqr(to) > MAX_CLIP_DISTANCE * MAX_CLIP_DISTANCE
                || level.isOutsideBuildHeight(a) || level.isOutsideBuildHeight(b)
                || !level.getWorldBorder().isWithinBounds(a) || !level.getWorldBorder().isWithinBounds(b)) return false;
        // Vanilla collider shapes may inspect the neighbor cells at an intersected boundary.
        for (int x = (Math.min(a.getX(), b.getX()) - 1) >> 4; x <= (Math.max(a.getX(), b.getX()) + 1) >> 4; x++) {
            for (int z = (Math.min(a.getZ(), b.getZ()) - 1) >> 4; z <= (Math.max(a.getZ(), b.getZ()) + 1) >> 4; z++) {
                if (level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) == null) return false;
            }
        }
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, view.wearer))
                .getType() == HitResult.Type.MISS;
    }

    private static void draw(VertexConsumer out, Matrix4f pose, Vec3 camera, AmbientManaFlowGrid.Node start,
                             AmbientManaFlowGrid.Node end, double opacity, boolean first, boolean last,
                             AmbientManaFlowGrid.Fidelity fidelity) {
        // Each little wedge has a static leading tip along the measured signed direction.
        // No scrolling texture, temporal noise, particle speed or invented drift.
        boolean survey = fidelity == AmbientManaFlowGrid.Fidelity.COARSE;
        Vec3 a = start.position().lerp(end.position(), survey ? .045 : .12).subtract(camera);
        Vec3 b = start.position().lerp(end.position(), survey ? .955 : .9).subtract(camera);
        Vec3 along = b.subtract(a);
        Vec3 side = along.cross(a.lerp(b, .5));
        if (side.lengthSqr() < 1e-8) side = along.cross(Math.abs(along.normalize().y) < .9 ? UP : EAST);
        side = side.normalize();
        double density = (start.density() + end.density()) * .5;
        double width = (.016 + .019 * density) * (1 + (fidelity.spacing - 1) * .15);
        Vec3 base = side.scale(width);
        Vec3 tip = side.scale(width * .26);
        Ink tailInk = ink(start, opacity * (first ? .37 : .65));
        Ink tipInk = ink(end, opacity * (last ? .46 : 1));
        put(out, pose, a.add(base), tailInk);
        put(out, pose, b.add(tip), tipInk);
        put(out, pose, b.subtract(tip), tipInk);
        put(out, pose, a.subtract(base), tailInk);
    }

    private record Ink(int r, int g, int b, int a) {}
    private static Ink ink(AmbientManaFlowGrid.Node node, double opacity) {
        double density = node.density();
        return new Ink((int) (139 + 104 * density), (int) (94 + 89 * density), (int) (183 - 70 * density),
                (int) ((36 + 106 * node.flowStrength()) * opacity));
    }

    private static void put(VertexConsumer out, Matrix4f pose, Vec3 position, Ink ink) {
        out.addVertex(pose, (float) position.x, (float) position.y, (float) position.z)
                .setColor(ink.r, ink.g, ink.b, ink.a);
    }

    private static void renderLens(RenderGuiEvent.Pre event) {
        var client = Minecraft.getInstance();
        if (client.options.hideGui || client.screen != null || !client.options.getCameraType().isFirstPerson()) return;
        Seen view = current(client);
        if (view == null || lens == null) return;
        long now = view.level.getGameTime();
        if (!lens.belongsTo(view.level, view.wearer, now)) return;
        double age = now - lens.startedAt() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var gui = event.getGuiGraphics();
        // Render underneath the whole vanilla HUD; no dimming shader or center compositing.
        for (var stroke : GoggleLensTreatment.layout(gui.guiWidth(), gui.guiHeight(),
                ClientPresentationRuntime.accessibility(), age))
            gui.fill(stroke.left(), stroke.top(), stroke.right(), stroke.bottom(), stroke.argb());
    }

    private static void renderHud(RenderGuiEvent.Post event) {
        Minecraft client = Minecraft.getInstance();
        Seen view = current(client);
        if (view == null || client.options.hideGui || client.screen != null) return;
        Component scale = Component.translatable(switch (view.packet.mode()) {
            case COARSE -> "hud.vector_regnum.ambient_mana.coarse";
            case MIDDLE -> "hud.vector_regnum.ambient_mana.middle";
            case FINE -> "hud.vector_regnum.ambient_mana.fine";
        });
        Vec3 eye = view.wearer.getEyePosition(), aim = view.wearer.getViewVector(1);
        Vec3 focus = Vec3.atCenterOf(view.packet.origin());
        var sample = view.wearer.blockPosition().equals(view.packet.listener())
                && supported(view, eye, aim, focus, focus) && open(view, eye, focus) ? view.grid.midpointSample() : null;
        Component line = sample == null ? Component.translatable("hud.vector_regnum.ambient_mana.unavailable", scale)
                : Component.translatable("hud.vector_regnum.ambient_mana", scale, (int) Math.round(sample.density() * 100));
        var gui = event.getGuiGraphics();
        int width = client.font.width(line);
        int x = Math.max(4, gui.guiWidth() - width - 8);
        int y = gui.guiHeight() - 28;
        gui.fill(x - 4, y - 3, x + width + 4, y + 12, 0xC42B2134);
        gui.drawString(client.font, line, x, y, 0xFFF2C98D, false);
    }
}
