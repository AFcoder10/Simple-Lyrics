import 'package:simple_lyrics/core/font_fallbacks.dart';
import 'dart:async';
import 'dart:ui';
import 'package:flutter/material.dart';
import 'package:flutter/scheduler.dart';
import 'package:flutter/services.dart';

import '../core/platform_capabilities.dart';
import '../models/media_state.dart';
import '../services/media_session_service.dart';
import '../services/playback_clock.dart';
import '../services/settings_service.dart';
import 'animated_artwork_player.dart';
import 'playback_controls.dart';

class FullScreenArtwork extends StatefulWidget {
  final Uint8List? artBytes;
  final String title;
  final String artist;
  final MediaState mediaState;
  final MediaSessionService service;

  const FullScreenArtwork({
    super.key,
    required this.artBytes,
    required this.title,
    required this.artist,
    required this.mediaState,
    required this.service,
  });

  @override
  State<FullScreenArtwork> createState() => _FullScreenArtworkState();
}

class _FullScreenArtworkState extends State<FullScreenArtwork>
  with TickerProviderStateMixin {
  late MediaState _mediaState;
  final ValueNotifier<Duration> _visualPositionNotifier = ValueNotifier<Duration>(Duration.zero);
  final ValueNotifier<double> _dragOffsetY = ValueNotifier<double>(0.0);
  late final PlaybackClock _clock = PlaybackClock(nativeLag: defaultNativeLag);
  VoidCallback? _seekRequestedListener;
  VoidCallback? _advancingRequestedListener;
  late final Ticker _positionTicker;
  late final AnimationController _entryController;
  late final AnimationController _dragResetController;
  double _dragResetFrom = 0.0;
  StreamSubscription<MediaState>? _subscription;
  Timer? _immersiveTimer;

  @override
  void initState() {
    super.initState();
    _mediaState = widget.mediaState;
    final seedPosition = widget.service.displayPosition > Duration.zero &&
            defaultNativeLag == Duration.zero &&
            (_mediaState.duration <= Duration.zero ||
                widget.service.displayPosition <= _mediaState.duration)
        ? widget.service.displayPosition
        : _mediaState.position;
    _clock.sync(
      position: seedPosition,
      isPlaying: _mediaState.isAdvancing,
      duration: _mediaState.duration,
      playbackRate: _mediaState.playbackRate,
      songChanged: true,
    );
    _visualPositionNotifier.value = _clock.position;
    _positionTicker = createTicker((_) => _tickVisualPosition());
    _syncTickerState();

    _entryController = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 550),
    )..forward();

    _dragResetController = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 240),
    )..addListener(() {
        final t = Curves.easeOutCubic.transform(_dragResetController.value);
        _dragOffsetY.value = _dragResetFrom * (1.0 - t);
      });

    _subscription = widget.service.mediaStateStream.listen(_onMediaStateUpdate);

    _seekRequestedListener = () {
      final target = widget.service.seekRequested.value;
      if (target != null && mounted) {
        _clock.beginSeek(target);
        _visualPositionNotifier.value = _clock.position;
        _syncTickerState();
      }
    };
    widget.service.seekRequested.addListener(_seekRequestedListener!);

    _advancingRequestedListener = () {
      final advancing = widget.service.advancingRequested.value;
      if (advancing != null && mounted) {
        _clock.setAdvancing(advancing);
        _visualPositionNotifier.value = _clock.position;
        _syncTickerState();
      }
    };
    widget.service.advancingRequested.addListener(_advancingRequestedListener!);

    // Defer hiding system bars until after the 550ms Hero entry flight so
    // Android does not trigger a window inset resize & relayout mid-flight.
    _immersiveTimer = Timer(const Duration(milliseconds: 560), () {
      if (mounted) {
        SystemChrome.setEnabledSystemUIMode(SystemUiMode.immersive);
      }
    });
  }

  void _syncTickerState() {
    final shouldTick = _mediaState.isAdvancing || _clock.previewing;
    if (shouldTick && !_positionTicker.isActive) {
      _positionTicker.start();
    } else if (!shouldTick && _positionTicker.isActive) {
      _positionTicker.stop();
    }
  }

  void _onMediaStateUpdate(MediaState state) {
    if (!mounted) return;
    final previousState = _mediaState;
    final songChanged = state.title != previousState.title ||
        state.artist != previousState.artist;

    setState(() {
      _mediaState = state;
    });

    if (state.isEmpty) {
      _clock.reset();
    } else {
      _clock.sync(
        position: state.position,
        isPlaying: state.isAdvancing,
        duration: state.duration,
        playbackRate: state.playbackRate,
        songChanged: songChanged,
      );
    }
    _visualPositionNotifier.value = _clock.position;
    _syncTickerState();
  }

  void _tickVisualPosition() {
    final nextPosition = _clock.position;
    if (nextPosition == _visualPositionNotifier.value) return;
    _visualPositionNotifier.value = nextPosition;
  }

  void _previewVisualPosition(Duration position) {
    final duration = _mediaState.duration;
    final clampedPosition = duration > Duration.zero && position > duration
        ? duration
        : position;

    if (!_clock.previewing) _clock.beginPreview();
    _clock.updatePreview(clampedPosition);
    _visualPositionNotifier.value = _clock.position;
  }

  void _setPositionPreviewing(bool isPreviewing) {
    if (isPreviewing) {
      _clock.beginPreview();
    } else {
      _clock.endPreview();
    }
    _visualPositionNotifier.value = _clock.position;
    _syncTickerState();
  }

  @override
  void dispose() {
    if (_seekRequestedListener != null) {
      widget.service.seekRequested.removeListener(_seekRequestedListener!);
      _seekRequestedListener = null;
    }
    if (_advancingRequestedListener != null) {
      widget.service.advancingRequested
          .removeListener(_advancingRequestedListener!);
      _advancingRequestedListener = null;
    }
    _immersiveTimer?.cancel();
    _positionTicker.dispose();
    _entryController.dispose();
    _dragResetController.dispose();
    _dragOffsetY.dispose();
    _subscription?.cancel();
    _visualPositionNotifier.dispose();
    // Restore system UI when exiting fullscreen
    SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
    SystemChrome.setSystemUIOverlayStyle(
      const SystemUiOverlayStyle(
        statusBarColor: Colors.transparent,
        statusBarIconBrightness: Brightness.light,
        systemNavigationBarColor: Colors.transparent,
        systemNavigationBarIconBrightness: Brightness.light,
        systemNavigationBarDividerColor: Colors.transparent,
        systemNavigationBarContrastEnforced: false,
      ),
    );
    super.dispose();
  }

  void _onVerticalDragStart(DragStartDetails details) {
    if (_dragResetController.isAnimating) {
      _dragResetController.stop();
    }
  }

  void _onVerticalDragUpdate(DragUpdateDetails details, double screenHeight) {
    final next = (_dragOffsetY.value + details.delta.dy)
        .clamp(0.0, screenHeight * 0.60);
    _dragOffsetY.value = next;
  }

  void _resetDrag() {
    if (_dragOffsetY.value <= 0.5) {
      _dragOffsetY.value = 0.0;
      return;
    }
    _dragResetFrom = _dragOffsetY.value;
    _dragResetController.forward(from: 0.0);
  }

  void _onVerticalDragEnd(DragEndDetails details) {
    final velocity = details.primaryVelocity ?? 0.0;
    if (_dragOffsetY.value > 110.0 || velocity > 650.0) {
      HapticFeedback.lightImpact();
      Navigator.of(context).pop();
      return;
    }
    _resetDrag();
  }

  void _onHorizontalDragEnd(DragEndDetails details) {
    _resetDrag();
    final velocity = details.primaryVelocity ?? 0.0;
    if (velocity < -420.0) {
      HapticFeedback.selectionClick();
      widget.service.next();
    } else if (velocity > 420.0) {
      HapticFeedback.selectionClick();
      widget.service.previous();
    }
  }

  @override
  Widget build(BuildContext context) {
    final metadataFade = CurvedAnimation(
      parent: _entryController,
      curve: const Interval(0.70, 1.0, curve: Curves.easeOutCubic),
    );
    final controlsFade = CurvedAnimation(
      parent: _entryController,
      curve: const Interval(0.82, 1.0, curve: Curves.easeOutCubic),
    );

    return PopScope(
      canPop: true,
      child: ValueListenableBuilder<bool>(
        valueListenable: SettingsService().showBackgroundInFullScreenArtwork,
        builder: (context, showBg, _) {
          return Scaffold(
            backgroundColor: showBg ? Colors.transparent : Colors.black,
            body: ValueListenableBuilder<bool>(
              valueListenable: SettingsService().animatedArtworkEnabled,
          builder: (context, animatedEnabled, _) {
            final hasTallUrl = _mediaState.tallMasterUrl != null &&
                _mediaState.tallMasterUrl!.isNotEmpty;

            final isLiveActive = animatedEnabled && hasTallUrl;

            final songChanged = _mediaState.title != widget.title ||
                _mediaState.artist != widget.artist;
            final trackKey = '${_mediaState.title}|${_mediaState.artist}';

            final art = _mediaState.albumArtBytes ??
                (songChanged ? null : widget.artBytes) ??
                _mediaState.thumbnailArtBytes;
            final hasArt = art != null && art.isNotEmpty;
            final isPlaying = _mediaState.isPlaying;

            final staticPlaceholder = AnimatedSwitcher(
              duration: const Duration(milliseconds: 350),
              switchInCurve: Curves.easeOutCubic,
              switchOutCurve: Curves.easeInCubic,
              child: hasArt
                  ? Image.memory(
                      art,
                      key: ValueKey('art_${trackKey}_${art.length}'),
                      fit: BoxFit.cover,
                      gaplessPlayback: true,
                    )
                  : Container(
                      key: const ValueKey('art_empty'),
                      decoration: BoxDecoration(
                        gradient: LinearGradient(
                          begin: Alignment.topLeft,
                          end: Alignment.bottomRight,
                          colors: [
                            Colors.grey.shade800,
                            Colors.grey.shade900,
                          ],
                        ),
                      ),
                      child: const Center(
                        child: Icon(Icons.music_note, size: 64, color: Colors.white24),
                      ),
                    ),
            );

            Widget buildBlurredBackdrop() {
              if (showBg) {
                return const SizedBox.expand();
              }
              if (!hasArt) return staticPlaceholder;

              // Cached low-res blurred art eliminates the second video player and
              // double per-frame BackdropFilter overhead during live playback.
              return RepaintBoundary(
                child: ClipRect(
                  child: Transform.scale(
                    scale: 1.25,
                    child: Stack(
                      fit: StackFit.expand,
                      children: [
                        ImageFiltered(
                          imageFilter: ImageFilter.blur(
                            sigmaX: 46,
                            sigmaY: 46,
                            tileMode: TileMode.clamp,
                          ),
                          child: Image.memory(
                            art,
                            fit: BoxFit.cover,
                            cacheWidth: 48,
                            cacheHeight: 48,
                            filterQuality: FilterQuality.low,
                            gaplessPlayback: true,
                          ),
                        ),
                        const DecoratedBox(
                          decoration: BoxDecoration(
                            gradient: LinearGradient(
                              begin: Alignment.topCenter,
                              end: Alignment.bottomCenter,
                              colors: [
                                Color(0x28000000),
                                Color(0x55000000),
                              ],
                            ),
                          ),
                        ),
                      ],
                    ),
                  ),
                ),
              );
            }

            final tallStaticBackground = _mediaState.tallMasterUrl != null &&
                    _mediaState.tallMasterUrl!.isNotEmpty &&
                    !animatedEnabled &&
                    hasArt
                ? RepaintBoundary(
                    child: Image.memory(
                      art,
                      fit: BoxFit.fitWidth,
                      alignment: Alignment.bottomCenter,
                      gaplessPlayback: true,
                    ),
                  )
                : buildBlurredBackdrop();

            const minSpace = 160.0;
            final screenWidth = MediaQuery.of(context).size.width;
            final screenHeight = MediaQuery.of(context).size.height;
            final double size = (screenHeight - 2 * minSpace).clamp(screenWidth * 0.5, screenWidth * 0.92);
            final liveVideoHeight = screenWidth * (4 / 3);
            final liveFadeHeight = (screenWidth * 0.56).clamp(180.0, 260.0);

            return ValueListenableBuilder<double>(
              valueListenable: _dragOffsetY,
              builder: (context, dragY, child) {
                final dragProgress = (dragY / 260.0).clamp(0.0, 1.0);
                final scale = 1.0 - (0.08 * dragProgress);
                final radius = 22.0 * dragProgress;

                // Keep widget tree structure identical whether dragY is 0 or > 0
                // so the inner GestureDetector and AnimatedArtworkPlayer never
                // unmount mid-drag and get stuck.
                return Transform.translate(
                  offset: Offset(0.0, dragY * 0.85),
                  child: Transform.scale(
                    scale: scale,
                    alignment: Alignment.center,
                    child: ClipRRect(
                      clipBehavior: radius > 0.1 ? Clip.antiAlias : Clip.none,
                      borderRadius: BorderRadius.circular(radius),
                      child: child,
                    ),
                  ),
                );
              },
              child: Stack(
                children: [
                  // 1. Live mirrored ambient extension in the bottom half (single decoder,
                  //    zero BackdropFilter readback) when Live Artwork is active.
                  if (isLiveActive)
                    Positioned(
                      left: 0,
                      right: 0,
                      top: (liveVideoHeight - liveFadeHeight - 24).clamp(0.0, screenHeight),
                      bottom: 0,
                      child: IgnorePointer(
                        child: AnimatedArtworkReflection(
                          url: _mediaState.tallMasterUrl!,
                          placeholder: buildBlurredBackdrop(),
                        ),
                      ),
                    ),

                  // 2. Artwork Stage (Static Centered Card <-> Live Full-Bleed)
                  Positioned.fill(
                    child: AnimatedAlign(
                      duration: const Duration(milliseconds: 700),
                      curve: Curves.easeInOutCubic,
                      alignment: isLiveActive ? Alignment.topCenter : const Alignment(0, -0.20),
                      child: AnimatedScale(
                        scale: isLiveActive ? 1.0 : (isPlaying ? 1.0 : 0.88),
                        duration: const Duration(milliseconds: 420),
                        curve: Curves.easeOutCubic,
                        child: Hero(
                          tag: 'album_art',
                          createRectTween: (begin, end) =>
                              RectTween(begin: begin, end: end),
                          child: AnimatedContainer(
                            duration: const Duration(milliseconds: 700),
                            curve: Curves.easeInOutCubic,
                            width: isLiveActive ? screenWidth : size,
                            height: isLiveActive ? screenHeight : size,
                            decoration: BoxDecoration(
                              borderRadius: isLiveActive
                                  ? BorderRadius.zero
                                  : BorderRadius.circular(12),
                              boxShadow: isLiveActive
                                  ? const []
                                  : [
                                      BoxShadow(
                                        color: Colors.black.withValues(
                                          alpha: isPlaying ? 0.48 : 0.24,
                                        ),
                                        blurRadius: isPlaying ? 26 : 14,
                                        spreadRadius: isPlaying ? 2 : 0,
                                        offset: Offset(0, isPlaying ? 12 : 6),
                                      ),
                                    ],
                            ),
                            clipBehavior: Clip.antiAlias,
                            child: AnimatedSwitcher(
                              duration: const Duration(milliseconds: 650),
                              switchInCurve: Curves.easeOutCubic,
                              switchOutCurve: Curves.easeInCubic,
                              transitionBuilder: (child, animation) {
                                return FadeTransition(
                                  opacity: animation,
                                  child: child,
                                );
                              },
                              child: isLiveActive
                                  ? RepaintBoundary(
                                      key: ValueKey('live_art_${_mediaState.tallMasterUrl}'),
                                      child: ShaderMask(
                                        shaderCallback: (rect) {
                                          // Multi-stop S-curve fade so the 3:4 video dissolves
                                          // invisibly into the blurred reflection below.
                                          final videoBottom = liveVideoHeight;
                                          final fadeStart = ((videoBottom - liveFadeHeight) / screenHeight).clamp(0.0, 1.0);
                                          final fadeEnd = (videoBottom / screenHeight).clamp(0.0, 1.0);
                                          final span = (fadeEnd - fadeStart).clamp(0.001, 1.0);

                                          return LinearGradient(
                                            begin: Alignment.topCenter,
                                            end: Alignment.bottomCenter,
                                            colors: const [
                                              Color(0xFF000000),
                                              Color(0xFF000000),
                                              Color(0xD8000000),
                                              Color(0x78000000),
                                              Color(0x26000000),
                                              Colors.transparent,
                                              Colors.transparent,
                                            ],
                                            stops: [
                                              0.0,
                                              fadeStart,
                                              fadeStart + span * 0.28,
                                              fadeStart + span * 0.58,
                                              fadeStart + span * 0.82,
                                              fadeEnd,
                                              1.0,
                                            ],
                                          ).createShader(rect);
                                        },
                                        blendMode: BlendMode.dstIn,
                                        child: AnimatedArtworkPlayer(
                                          url: _mediaState.tallMasterUrl!,
                                          placeholder: tallStaticBackground,
                                          fit: BoxFit.fitWidth,
                                          alignment: Alignment.topCenter,
                                        ),
                                      ),
                                    )
                                  : SizedBox.expand(
                                      key: const ValueKey('static_art'),
                                      child: staticPlaceholder,
                                    ),
                            ),
                          ),
                        ),
                      ),
                    ),
                  ),

                  // 3. Calm pause veil for live artwork + subtle legibility tint
                  if (isLiveActive)
                    Positioned.fill(
                      child: IgnorePointer(
                        child: AnimatedContainer(
                          duration: const Duration(milliseconds: 400),
                          curve: Curves.easeOutCubic,
                          color: Colors.black.withValues(
                            alpha: isPlaying ? 0.04 : 0.22,
                          ),
                        ),
                      ),
                    ),

                  // 4. Tap / Interactive Pull-Down Dismiss / Swipe-to-Skip Layer
                  GestureDetector(
                    onTap: () => Navigator.of(context).pop(),
                    onVerticalDragStart: _onVerticalDragStart,
                    onVerticalDragUpdate: (d) =>
                        _onVerticalDragUpdate(d, screenHeight),
                    onVerticalDragEnd: _onVerticalDragEnd,
                    onVerticalDragCancel: _resetDrag,
                    onHorizontalDragEnd: _onHorizontalDragEnd,
                    behavior: HitTestBehavior.translucent,
                    child: const SizedBox.expand(),
                  ),

                  // 5. Dynamic Overlay Panel for Metadata and Playback Controls
                  Positioned.fill(
                    child: AnimatedSwitcher(
                      duration: const Duration(milliseconds: 550),
                      switchInCurve: Curves.easeInOutCubic,
                      switchOutCurve: Curves.easeInOutCubic,
                      transitionBuilder: (child, animation) {
                        return FadeTransition(
                          opacity: animation,
                          child: child,
                        );
                      },
                      child: isLiveActive
                          ? SizedBox.expand(
                              key: const ValueKey('live_layout'),
                              child: _buildLiveOverlays(metadataFade, controlsFade),
                            )
                          : SizedBox.expand(
                              key: const ValueKey('static_layout'),
                              child: _buildStaticOverlays(size, metadataFade, controlsFade),
                            ),
                    ),
                  ),
                ],
              ),
            );
          },
        ),
      );
    },
  ),
);
}

  Widget _buildAnimatedMetadata({bool leftAlign = false}) {
    final trackKey = '${_mediaState.title}|${_mediaState.artist}|$leftAlign';
    final horizontalPad = leftAlign ? 24.0 : 40.0;
    final align = leftAlign ? TextAlign.left : TextAlign.center;
    final shadowList = leftAlign
        ? const [
            Shadow(
              color: Color(0x55000000),
              blurRadius: 14,
              offset: Offset(0, 2),
            ),
          ]
        : null;

    return AnimatedSwitcher(
      duration: const Duration(milliseconds: 280),
      switchInCurve: Curves.easeOutCubic,
      switchOutCurve: Curves.easeInCubic,
      transitionBuilder: (child, animation) {
        final slide = Tween<Offset>(
          begin: const Offset(0.0, 0.08),
          end: Offset.zero,
        ).animate(animation);
        return FadeTransition(
          opacity: animation,
          child: SlideTransition(position: slide, child: child),
        );
      },
      child: Column(
        key: ValueKey(trackKey),
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment:
            leftAlign ? CrossAxisAlignment.start : CrossAxisAlignment.center,
        children: [
          Material(
            type: MaterialType.transparency,
            child: Padding(
              padding: EdgeInsets.symmetric(horizontal: horizontalPad),
              child: SizedBox(
                width: double.infinity,
                child: Text(
                  _mediaState.title,
                  textAlign: align,
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(
                    fontFamily: 'Display',
                    fontFamilyFallback: kGlobalFontFallbacks,
                    color: Colors.white,
                    fontSize: leftAlign ? 23 : 24,
                    fontWeight: FontWeight.w700,
                    letterSpacing: -0.5,
                    shadows: shadowList,
                  ),
                ),
              ),
            ),
          ),
          const SizedBox(height: 6),
          Material(
            type: MaterialType.transparency,
            child: Padding(
              padding: EdgeInsets.symmetric(horizontal: horizontalPad),
              child: SizedBox(
                width: double.infinity,
                child: Text(
                  _mediaState.artist,
                  textAlign: align,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(
                    fontFamily: 'Display',
                    fontFamilyFallback: kGlobalFontFallbacks,
                    color: Colors.white.withValues(alpha: leftAlign ? 0.80 : 0.75),
                    fontSize: leftAlign ? 17 : 16,
                    fontWeight: leftAlign ? FontWeight.w500 : FontWeight.w400,
                    shadows: shadowList,
                  ),
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildLiveOverlays(Animation<double> metadataFade, Animation<double> controlsFade) {
    return Align(
      alignment: Alignment.bottomCenter,
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          FadeTransition(
            opacity: metadataFade,
            child: _buildAnimatedMetadata(leftAlign: true),
          ),
          const SizedBox(height: 16),
          FadeTransition(
            opacity: controlsFade,
            child: PlaybackControls(
              key: const ValueKey('live_controls'),
              mediaState: _mediaState,
              positionNotifier: _visualPositionNotifier,
              service: widget.service,
              visible: true,
              onInteraction: () {},
              onPositionPreview: _previewVisualPosition,
              onPositionPreviewing: _setPositionPreviewing,
              transparentBackground: true,
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildStaticOverlays(double size, Animation<double> metadataFade, Animation<double> controlsFade) {
    final screenHeight = MediaQuery.of(context).size.height;
    final centerY = (screenHeight / 2) - 0.20 * (screenHeight / 2 - size / 2);
    final bottomOfCard = centerY + (size / 2);

    return Stack(
      children: [
        Positioned(
          left: 0,
          right: 0,
          top: bottomOfCard,
          bottom: 0,
          child: Column(
            children: [
              Expanded(
                child: Align(
                  alignment: const Alignment(0, -0.35),
                  child: FadeTransition(
                    opacity: metadataFade,
                    child: _buildAnimatedMetadata(),
                  ),
                ),
              ),
              FadeTransition(
                opacity: controlsFade,
                child: PlaybackControls(
                  key: const ValueKey('static_controls'),
                  mediaState: _mediaState,
                  positionNotifier: _visualPositionNotifier,
                  service: widget.service,
                  visible: true,
                  onInteraction: () {},
                  onPositionPreview: _previewVisualPosition,
                  onPositionPreviewing: _setPositionPreviewing,
                  transparentBackground: false,
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}
