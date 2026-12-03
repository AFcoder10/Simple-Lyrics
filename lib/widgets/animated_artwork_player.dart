import 'dart:async';
import 'dart:ui' as ui;

import 'package:flutter/material.dart';
import 'package:media_kit/media_kit.dart';
import 'package:media_kit_video/media_kit_video.dart';
import 'package:video_player/video_player.dart';

import '../core/platform_capabilities.dart';

/// A premium, self-contained video player for HLS animated artwork.
/// Streams looping, muted videos and handles seamless transitions between tracks.
class AnimatedArtworkPlayer extends StatefulWidget {
  final String url;
  final Widget placeholder;
  final BoxFit fit;
  final Alignment alignment;
  final bool enableCrossFade;

  const AnimatedArtworkPlayer({
    super.key,
    required this.url,
    required this.placeholder,
    this.fit = BoxFit.cover,
    this.alignment = Alignment.center,
    this.enableCrossFade = true,
  });

  /// Preloads and holds at most one tall HLS stream initialized & paused in the
  /// background so opening FullScreenArtwork shows live video immediately.
  static Future<void> setPreloadedTallUrl(String? url) =>
      _AnimatedArtworkPlayerState._setPreloadedTallUrl(url);

  @override
  State<AnimatedArtworkPlayer> createState() => _AnimatedArtworkPlayerState();
}

class _AnimatedArtworkPlayerState extends State<AnimatedArtworkPlayer> {
  static final Map<String, VideoPlayerController> _controllerCache = {};
  static final Map<String, Future<bool>> _inFlightInits = {};
  static final Map<String, int> _refCount = {};
  static final ValueNotifier<int> _cacheVersion = ValueNotifier<int>(0);
  static String? _preloadedUrl;

  VideoPlayerController? _controller;
  VideoPlayerController? _oldController;
  String? _activeUrl;
  String? _oldUrl;
  bool _isInitialized = false;
  bool _showNewVideo = false;
  bool _tickerEnabled = true;

  static Future<bool> _ensureInitialized(String url) {
    final existingFuture = _inFlightInits[url];
    if (existingFuture != null) return existingFuture;

    final existingController = _controllerCache[url];
    if (existingController != null && existingController.value.isInitialized) {
      return Future<bool>.value(true);
    }

    final controller = existingController ??
        VideoPlayerController.networkUrl(
          Uri.parse(url),
          videoPlayerOptions: VideoPlayerOptions(mixWithOthers: true),
        );
    _controllerCache[url] = controller;
    _refCount.putIfAbsent(url, () => 0);

    final initFuture = () async {
      try {
        await controller.initialize();
        await controller.setLooping(true);
        await controller.setVolume(0.0);
        _cacheVersion.value++;
        return true;
      } catch (e) {
        debugPrint('AnimatedArtworkPlayer initialization error: $e');
        return false;
      } finally {
        _inFlightInits.remove(url);
      }
    }();

    _inFlightInits[url] = initFuture;
    return initFuture;
  }

  static Future<void> _setPreloadedTallUrl(String? url) async {
    final normalized = (url != null && url.isNotEmpty) ? url : null;
    if (_preloadedUrl == normalized) return;

    final previousPreload = _preloadedUrl;
    _preloadedUrl = normalized;

    if (previousPreload != null && (_refCount[previousPreload] ?? 0) <= 0) {
      final oldCtrl = _controllerCache.remove(previousPreload);
      _refCount.remove(previousPreload);
      _inFlightInits.remove(previousPreload);
      oldCtrl?.dispose();
    }

    if (normalized == null || !supportsVideoPlayback) return;

    final ok = await _ensureInitialized(normalized);
    final ctrl = _controllerCache[normalized];
    if (ctrl == null) return;

    if (!ok ||
        (_preloadedUrl != normalized && (_refCount[normalized] ?? 0) <= 0)) {
      if ((_refCount[normalized] ?? 0) <= 0) {
        _controllerCache.remove(normalized);
        _refCount.remove(normalized);
        ctrl.dispose();
      }
      return;
    }

    if ((_refCount[normalized] ?? 0) <= 0 && ctrl.value.isPlaying) {
      await ctrl.pause();
    }
  }

  @override
  void initState() {
    super.initState();
    _initializePlayer(widget.url, fromInit: true);
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _tickerEnabled = TickerMode.valuesOf(context).enabled;
    final ctrl = _controller;
    if (ctrl != null && ctrl.value.isInitialized) {
      if (!_tickerEnabled && ctrl.value.isPlaying) {
        unawaited(ctrl.pause());
      } else if (_tickerEnabled && !ctrl.value.isPlaying) {
        unawaited(ctrl.play());
      }
    }
  }

  @override
  void didUpdateWidget(covariant AnimatedArtworkPlayer oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.url != oldWidget.url) {
      _transitionToNewUrl(oldWidget.url, widget.url);
    }
  }

  Future<void> _initializePlayer(String url, {bool fromInit = false}) async {
    if (url.isEmpty || !supportsVideoPlayback) return;

    _activeUrl = url;
    final cached = _controllerCache[url];
    final alreadyReady = cached != null && cached.value.isInitialized;
    _refCount[url] = (_refCount[url] ?? 0) + 1;

    if (alreadyReady) {
      _controller = cached;
      _isInitialized = true;
      _showNewVideo = true;
      if (_tickerEnabled && !cached.value.isPlaying) {
        unawaited(cached.play());
      }
      if (!fromInit && mounted) {
        setState(() {});
      }
      return;
    }

    final ok = await _ensureInitialized(url);
    final controller = _controllerCache[url];

    if (!mounted || _activeUrl != url || !ok || controller == null) {
      _releaseController(url, controller);
      return;
    }

    _controller = controller;
    if (_tickerEnabled && !controller.value.isPlaying) {
      await controller.play();
    }

    if (!mounted || _activeUrl != url) {
      _releaseController(url, controller);
      return;
    }

    setState(() {
      _isInitialized = true;
      _showNewVideo = true;
    });
  }

  void _releaseController(String url, VideoPlayerController? controller) {
    if (!_refCount.containsKey(url)) {
      controller?.dispose();
      return;
    }
    final next = _refCount[url]! - 1;
    if (next <= 0) {
      if (_preloadedUrl == url && controller != null) {
        // Keep the current track's preloaded tall stream initialized & paused
        // so re-opening FullScreenArtwork resumes immediately.
        _refCount[url] = 0;
        if (controller.value.isInitialized && controller.value.isPlaying) {
          controller.pause();
        }
      } else {
        _refCount.remove(url);
        _controllerCache.remove(url);
        controller?.dispose();
      }
    } else {
      _refCount[url] = next;
    }
  }

  void _transitionToNewUrl(String previousUrl, String newUrl) {
    if (!supportsVideoPlayback) return;

    if (!widget.enableCrossFade) {
      if (_controller != null || _activeUrl == previousUrl) {
        _releaseController(previousUrl, _controller);
        _controller = null;
      }
      _oldController = null;
      _oldUrl = null;
      _isInitialized = false;
      _showNewVideo = true;
      _initializePlayer(newUrl);
      return;
    }

    if (_oldController != null && _oldUrl != null) {
      _releaseController(_oldUrl!, _oldController);
      _oldController = null;
      _oldUrl = null;
    }

    if (_controller != null && _isInitialized) {
      _oldController = _controller;
      _oldUrl = previousUrl;
      _showNewVideo = false;
      _controller = null;

      final urlToDispose = _oldUrl!;
      final ctrlToDispose = _oldController!;
      Future.delayed(const Duration(milliseconds: 600), () {
        if (mounted && _oldController == ctrlToDispose) {
          _oldController = null;
          _oldUrl = null;
        }
        _releaseController(urlToDispose, ctrlToDispose);
      });
    } else if (_activeUrl == previousUrl) {
      _releaseController(previousUrl, _controller);
      _controller = null;
    }

    _isInitialized = false;
    _initializePlayer(newUrl);
  }

  @override
  void dispose() {
    if (_activeUrl != null) {
      _releaseController(_activeUrl!, _controller);
    }
    if (_oldController != null && _oldUrl != null) {
      _releaseController(_oldUrl!, _oldController);
    }
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    // Desktop has no video_player implementation, so HLS artwork is rendered by
    // media_kit instead. Keying on the URL makes a track change tear down and
    // rebuild the decoder, which avoids showing the previous track's frames
    // over the new one.
    if (supportsAnimatedArtwork) {
      if (widget.url.isEmpty) return widget.placeholder;
      return _MediaKitArtwork(
        key: ValueKey('media_kit_artwork:${widget.url}'),
        url: widget.url,
        placeholder: widget.placeholder,
        fit: widget.fit,
        alignment: widget.alignment,
      );
    }

    return Stack(
      fit: StackFit.expand,
      children: [
        // 1. Static Placeholder is always at the bottom
        widget.placeholder,

        if (!widget.enableCrossFade && _controller != null && _isInitialized)
          SizedBox.expand(
            child: FittedBox(
              fit: widget.fit,
              alignment: widget.alignment,
              clipBehavior: Clip.hardEdge,
              child: SizedBox(
                width: _controller!.value.size.width,
                height: _controller!.value.size.height,
                child: VideoPlayer(_controller!),
              ),
            ),
          ),

        // 2. Old Video playing during cross-fade transition
        if (widget.enableCrossFade && _oldController != null && _oldController!.value.isInitialized)
          AnimatedOpacity(
            opacity: _showNewVideo ? 0.0 : 1.0,
            duration: const Duration(milliseconds: 500),
            curve: Curves.easeInOut,
            child: SizedBox.expand(
              child: FittedBox(
                fit: widget.fit,
                alignment: widget.alignment,
                clipBehavior: Clip.hardEdge,
                child: SizedBox(
                  width: _oldController!.value.size.width,
                  height: _oldController!.value.size.height,
                  child: VideoPlayer(_oldController!),
                ),
              ),
            ),
          ),

        // 3. New Video fading in once initialized
        if (widget.enableCrossFade && _controller != null && _isInitialized)
          AnimatedOpacity(
            opacity: _showNewVideo ? 1.0 : 0.0,
            duration: const Duration(milliseconds: 500),
            curve: Curves.easeInOut,
            child: SizedBox.expand(
              child: FittedBox(
                fit: widget.fit,
                alignment: widget.alignment,
                clipBehavior: Clip.hardEdge,
                child: SizedBox(
                  width: _controller!.value.size.width,
                  height: _controller!.value.size.height,
                  child: VideoPlayer(_controller!),
                ),
              ),
            ),
          ),
      ],
    );
  }
}

/// Desktop animated-artwork renderer backed by media_kit (libmpv).
///
/// [video_player] ships no Windows implementation, so on Windows this is the
/// only path that can play Apple Music's animated artwork. The static artwork
/// stays underneath so the box is never empty while the stream buffers.
class _MediaKitArtwork extends StatefulWidget {
  final String url;
  final Widget placeholder;
  final BoxFit fit;
  final Alignment alignment;

  const _MediaKitArtwork({
    super.key,
    required this.url,
    required this.placeholder,
    this.fit = BoxFit.cover,
    this.alignment = Alignment.center,
  });

  @override
  State<_MediaKitArtwork> createState() => _MediaKitArtworkState();
}

class _MediaKitArtworkState extends State<_MediaKitArtwork> {
  Player? _player;
  VideoController? _controller;
  bool _ready = false;
  bool _failed = false;

  @override
  void initState() {
    super.initState();
    _open();
  }

  Future<void> _open() async {
    final player = Player();

    try {
      await player.open(Media(widget.url), play: true);
      // The source music app owns the audio; artwork is purely decorative.
      await player.setVolume(0.0);
      await player.setPlaylistMode(PlaylistMode.loop);
    } catch (e) {
      debugPrint('AnimatedArtworkPlayer media_kit error: $e');
      await player.dispose();
      if (mounted) {
        setState(() => _failed = true);
      }
      return;
    }

    if (!mounted) {
      await player.dispose();
      return;
    }

    setState(() {
      _player = player;
      _controller = VideoController(player);
      _ready = true;
    });
  }

  @override
  void dispose() {
    final player = _player;
    _player = null;
    _controller = null;
    if (player != null) {
      // Fire and forget: awaiting inside dispose would delay the next track.
      player.dispose();
    }
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    if (_failed || !_ready || _controller == null) {
      return widget.placeholder;
    }

    return Stack(
      fit: StackFit.expand,
      children: [
        // Static artwork underneath, so there is never a blank frame while the
        // HLS stream fills its buffer.
        widget.placeholder,
        Video(
          controller: _controller!,
          fit: widget.fit,
          alignment: widget.alignment,
          // Transparent so the placeholder shows through until the first frame
          // arrives, instead of flashing black over it.
          fill: Colors.transparent,
          controls: null,
          wakelock: false,
        ),
      ],
    );
  }
}

/// Renders a vertically mirrored, softly blurred live extension of the bottom
/// edge of an active [AnimatedArtworkPlayer] stream without spawning a second
/// video decoder or using expensive full-screen [BackdropFilter] readbacks.
class AnimatedArtworkReflection extends StatelessWidget {
  final String url;
  final Widget placeholder;

  const AnimatedArtworkReflection({
    super.key,
    required this.url,
    required this.placeholder,
  });

  @override
  Widget build(BuildContext context) {
    if (!supportsVideoPlayback || url.isEmpty) {
      return placeholder;
    }

    return ValueListenableBuilder<int>(
      valueListenable: _AnimatedArtworkPlayerState._cacheVersion,
      builder: (context, _, _) {
        final controller = _AnimatedArtworkPlayerState._controllerCache[url];
        if (controller == null || !controller.value.isInitialized) {
          return placeholder;
        }

        final videoSize = controller.value.size;
        if (videoSize.width <= 0 || videoSize.height <= 0) {
          return placeholder;
        }

        return ClipRect(
          child: Stack(
            fit: StackFit.expand,
            children: [
              // Cache the static blurred album-art glow separately so video
              // frames never re-run its Gaussian blur filter.
              RepaintBoundary(child: placeholder),
              // Single mirrored, softly blurred live pass over the cached glow.
              RepaintBoundary(
                child: Opacity(
                  opacity: 0.78,
                  child: FittedBox(
                    fit: BoxFit.cover,
                    alignment: Alignment.topCenter,
                    clipBehavior: Clip.hardEdge,
                    child: SizedBox(
                      width: 84,
                      height: 118,
                      child: ImageFiltered(
                        imageFilter: ui.ImageFilter.blur(
                          sigmaX: 10,
                          sigmaY: 12,
                          tileMode: ui.TileMode.clamp,
                        ),
                        child: Transform.scale(
                          scaleY: -1.0,
                          alignment: Alignment.center,
                          child: FittedBox(
                            fit: BoxFit.cover,
                            alignment: Alignment.bottomCenter,
                            clipBehavior: Clip.hardEdge,
                            child: ClipRect(
                              child: Align(
                                alignment: Alignment.bottomCenter,
                                heightFactor: 0.72,
                                child: SizedBox(
                                  width: videoSize.width,
                                  height: videoSize.height,
                                  child: VideoPlayer(controller),
                                ),
                              ),
                            ),
                          ),
                        ),
                      ),
                    ),
                  ),
                ),
              ),
              const DecoratedBox(
                decoration: BoxDecoration(
                  gradient: LinearGradient(
                    begin: Alignment.topCenter,
                    end: Alignment.bottomCenter,
                    colors: [
                      Color(0x00000000),
                      Color(0x22000000),
                      Color(0x52000000),
                    ],
                    stops: [0.0, 0.52, 1.0],
                  ),
                ),
              ),
            ],
          ),
        );
      },
    );
  }
}
