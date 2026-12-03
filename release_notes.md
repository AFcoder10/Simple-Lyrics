# Simple Lyrics v1.1.7

**What's New & Improved:**
- **Fluid 60fps Random-Drift Background:** Restored full native frame-rate updates on the downsampled blurred canvas with brisk, immediate cruising velocity and faster clockwise/counter-clockwise rotation turns—still strictly bounded to prevent any edge/corner black spots.
- **Revamped Settings Experience:** Redesigned mobile and Windows desktop Settings around a unified Apple Music-style grouped card layout with color-coded badges, live lyrics preview, exposed Performance Mode toggle, and numeric slider readouts (CI-compatible across Flutter 3.41.9+).
- **Android Stability & Performance Fixes:** Eliminated Vulkan/GPU memory spikes and multi-pass live reflection overhead, paused hidden background players when modals open, and gated `MediaKit` initialization to desktop only.
- **Full-Screen Live Artwork & Sync:** Preloads tall artwork in the background for instant playback, adds a richer blurred live reflection under controls, fixes pull-down dismiss drag, keeps static artwork expansion 1:1, and aligns lyrics/artwork requests with updated `bareminimum-lyrics` metadata hints.
