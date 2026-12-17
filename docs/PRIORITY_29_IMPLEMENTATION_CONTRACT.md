# Priority 29 release contract

Prepare Vector-Regnum 0.1.0-alpha.1 for Minecraft 1.21.1 and NeoForge
21.1.248. This is the first packaged NeoForge alpha, not a claim that its
balance has completed a human full-progression multiplayer playthrough.
The existing priority-28 working changes are part of the candidate and must
remain intact. The frozen Fabric implementation stays separate.

The candidate includes an actionable survival tutorial and advancement path,
Field Manual v15 with Spanish content and English fallback, original mod
block/item art, installation and migration instructions, a changelog, and
versioned binary/source artifacts with hashes and a source manifest. Existing
copyright terms remain unchanged; no third-party game/runtime JARs are redistributed. The source archive
includes the Gradle Wrapper build tool under its Apache-2.0 license.
Translation coverage and any English-only developer diagnostics are stated
explicitly. Semantic spell IDs and commands do not change with locale.

The parent owns integration, release documentation and the complete Hermes
ladder. Independent OpenAI GPT-6 Luna max tasks own tutorial resources, localization,
and art with non-overlapping files. No build, game, renderer or visual artifact
opens on NixOS. All runtime evidence comes from the guarded Hermes mirror,
its two owned development units and loopback port 25575.

Acceptance requires the complete JUnit/build and real NeoForge GameTest suite,
focused release checks, resource/script checks, fresh-public-clone overlay
diff, exact packaged-JAR inspection, a production target-pack boot with that
JAR, real process-restart restoration, Veil and built-in presentation checks,
and direct inspection of the new tutorial, locale and art in the client.
Record evidence and remaining limits in PRIORITY_29_VALIDATION.md. Do not mark
priority 29 complete before its release gates pass. Only directly inspected
in-game images may be curated for the Regnum Hub; caption renderer and scope
accurately. Clean up both owned units and verify port 25575 is free.
