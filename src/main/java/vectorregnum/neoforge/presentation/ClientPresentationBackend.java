package vectorregnum.neoforge.presentation;

import vectorregnum.core.presentation.PresentationAccessibility;

/** Optional client-only enhancement layer. The built-in renderer always runs first. */
interface ClientPresentationBackend {
    String id();

    void cueStarted(PresentationCueContext cue, PresentationAccessibility accessibility);

    void cueTick(PresentationCueContext cue, PresentationAccessibility accessibility,
            int localAge, int duration, double envelope);

    /** Whether every mark of a diagram has reached the screen so far, so nothing has to stand in for it. */
    default boolean drawsMarks() { return false; }

    void cueEnded(long cueId);

    void resourceReloaded();

    void clear();
}
