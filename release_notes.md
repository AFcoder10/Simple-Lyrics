# Simple Lyrics v1.1.6

**What's New & Improved:**
- **Revamped Settings Experience:** Redesigned mobile and Windows desktop Settings around a unified Apple Music-style grouped card layout with color-coded badges, live lyrics preview, exposed Performance Mode toggle, and numeric slider readouts.
- **Smoother Random-Drift Background:** Upgraded animated background motion so each layer rotates and drifts along independent random paths with zero out-of-bounds corners, paired with GPU-friendly blending (`BlendMode.plus`), downsampled rendering, and refined smart vibrancy (`4.5` default blur).
- **Android Stability & Performance Fixes:** Eliminated Vulkan/GPU memory spikes and multi-pass live reflection overhead, paused hidden background players when modals open, and gated `MediaKit` initialization to desktop only.
- **Full-Screen Live Artwork & Sync:** Preloads tall artwork in the background for instant playback, adds a richer blurred live reflection under controls, fixes pull-down dismiss drag, keeps static artwork expansion 1:1, and aligns lyrics/artwork requests with updated `bareminimum-lyrics` metadata hints.
