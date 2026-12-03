import 'dart:async';
import 'dart:math' as math;
import 'dart:ui' as ui;
import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter/scheduler.dart';
import '../services/settings_service.dart';

/// Full-screen animated blob background.
///
/// This intentionally avoids image layers, blur filters, rotated squares, and
/// clipped stacks. Every blob is painted as a radial circle directly on canvas,
/// so there are no rectangular layer bounds to leak into the animation.
class SpinningBlurBackground extends StatefulWidget {
  final Uint8List? albumArtBytes;
  final bool isPlaying;

  const SpinningBlurBackground({
    super.key,
    required this.albumArtBytes,
    this.isPlaying = true,
  });

  @override
  State<SpinningBlurBackground> createState() => _SpinningBlurBackgroundState();
}

class _SpinningBlurBackgroundState extends State<SpinningBlurBackground>
    with TickerProviderStateMixin {
  late final Ticker _spinTicker;
  final ValueNotifier<int> _motionVersion = ValueNotifier<int>(0);
  Duration _lastSpinElapsed = Duration.zero;
  double _accumulatedDt = 0.0;
  double _playMomentum = 1.0;
  late final AnimationController _fadeController;

  ui.Image? _cachedVibrantImage;
  ui.Image? _currentImage;
  ui.Image? _previousImage;
  int _artworkGeneration = 0;
  int _blurGeneration = 0;
  Timer? _blurDebounceTimer;
  late final BackgroundDriftState _drift;

  @override
  void initState() {
    super.initState();
    _playMomentum = widget.isPlaying ? 1.0 : 0.14;
    _drift = BackgroundDriftState.random();

    _spinTicker = createTicker((elapsed) {
      final dt = (elapsed - _lastSpinElapsed).inMicroseconds / 1e6;
      _lastSpinElapsed = elapsed;
      if (dt <= 0 || dt > 0.25) return;

      _accumulatedDt += dt;
      // Ambient blur swirls slowly; ~30fps looks identical while cutting
      // background GPU submissions 2-4x on 60-120Hz displays.
      if (_accumulatedDt < 0.032) return;
      final stepDt = _accumulatedDt;
      _accumulatedDt = 0.0;

      final targetMomentum = widget.isPlaying ? 1.0 : 0.14;
      final damp = 1.0 - math.exp(-stepDt * 2.4);
      _playMomentum += (targetMomentum - _playMomentum) * damp;
      if ((targetMomentum - _playMomentum).abs() < 0.002) {
        _playMomentum = targetMomentum;
      }

      final speed = SettingsService().blurAnimationSpeed.value.clamp(0.1, 10.0);
      _drift.step(stepDt * speed * _playMomentum);
      _motionVersion.value++;
    })..start();

    _fadeController = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 900),
      value: 1.0,
    );

    SettingsService().blurIntensity.addListener(_onBlurIntensityChanged);

    _updateArtworkImage();
  }

  @override
  void dispose() {
    SettingsService().blurIntensity.removeListener(_onBlurIntensityChanged);
    _blurDebounceTimer?.cancel();
    _spinTicker.dispose();
    _motionVersion.dispose();
    _fadeController.dispose();
    _cachedVibrantImage?.dispose();
    _currentImage?.dispose();
    _previousImage?.dispose();
    super.dispose();
  }

  void _onBlurIntensityChanged() {
    _blurDebounceTimer?.cancel();
    _blurDebounceTimer = Timer(const Duration(milliseconds: 70), () {
      if (!mounted) return;
      if (_cachedVibrantImage != null) {
        _reblurCachedVibrant();
      } else {
        _updateArtworkImage();
      }
    });
  }

  @override
  void didUpdateWidget(SpinningBlurBackground oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.albumArtBytes != widget.albumArtBytes) {
      _updateArtworkImage();
    }
  }

  /// Runs the two-pass blur directly on an already tone-mapped [vibrant]
  /// image without disposing [vibrant], so blur slider changes skip decode and
  /// pixel tone-mapping entirely.
  Future<ui.Image> _preBlurFromVibrant(ui.Image vibrant, double sigma) async {
    final w = vibrant.width;
    final h = vibrant.height;
    final rect = Rect.fromLTWH(0, 0, w.toDouble(), h.toDouble());

    if (sigma <= 0.05) {
      return _copyImage(vibrant);
    }

    // --- Pass 1: heavy blur ---
    final r1 = ui.PictureRecorder();
    final c1 = Canvas(r1, rect);
    c1.drawImage(
      vibrant,
      Offset.zero,
      Paint()
        ..imageFilter = ui.ImageFilter.blur(
          sigmaX: sigma,
          sigmaY: sigma,
          tileMode: TileMode.clamp,
        ),
    );
    final p1 = r1.endRecording();
    final pass1 = await p1.toImage(w, h);
    p1.dispose();

    // --- Pass 2: second blur pass for deeper diffusion ---
    final r2 = ui.PictureRecorder();
    final c2 = Canvas(r2, rect);
    c2.drawImage(
      pass1,
      Offset.zero,
      Paint()
        ..imageFilter = ui.ImageFilter.blur(
          sigmaX: sigma,
          sigmaY: sigma,
          tileMode: TileMode.clamp,
        ),
    );
    final p2 = r2.endRecording();
    final pass2 = await p2.toImage(w, h);
    p2.dispose();
    pass1.dispose();

    return pass2;
  }

  Future<ui.Image> _createVibrantHighlightSafeImage(ui.Image source) async {
    final byteData = await source.toByteData(format: ui.ImageByteFormat.rawRgba);
    if (byteData == null) return _copyImage(source);

    final inputBytes = Uint8List.fromList(byteData.buffer.asUint8List());
    final processed = await compute(_processVibrantRgbaBytes, inputBytes);
    return _decodeRgbaImage(processed, source.width, source.height);
  }

  Future<ui.Image> _copyImage(ui.Image source) async {
    final rect = Rect.fromLTWH(
      0,
      0,
      source.width.toDouble(),
      source.height.toDouble(),
    );
    final recorder = ui.PictureRecorder();
    final canvas = Canvas(recorder, rect);
    canvas.drawImage(source, Offset.zero, Paint());
    final picture = recorder.endRecording();
    final image = await picture.toImage(source.width, source.height);
    picture.dispose();
    return image;
  }

  Future<ui.Image> _decodeRgbaImage(Uint8List pixels, int width, int height) {
    final completer = Completer<ui.Image>();
    ui.decodeImageFromPixels(
      pixels,
      width,
      height,
      ui.PixelFormat.rgba8888,
      completer.complete,
    );
    return completer.future;
  }

  Future<void> _reblurCachedVibrant() async {
    final vibrant = _cachedVibrantImage;
    if (vibrant == null) return;

    final blurGen = ++_blurGeneration;
    final artGen = _artworkGeneration;

    try {
      final sigma = SettingsService().blurIntensity.value;
      final blurred = await _preBlurFromVibrant(vibrant, sigma);
      if (!mounted || artGen != _artworkGeneration || blurGen != _blurGeneration) {
        blurred.dispose();
        return;
      }
      final oldCurrent = _currentImage;
      setState(() {
        _currentImage = blurred;
      });
      oldCurrent?.dispose();
    } catch (e) {
      // Keep the existing image if blur fails mid-drag.
    }
  }

  Future<void> _updateArtworkImage() async {
    if (widget.albumArtBytes == null || widget.albumArtBytes!.isEmpty) {
      return;
    }

    final gen = ++_artworkGeneration;
    final blurGen = ++_blurGeneration;

    try {
      final ui.Codec codec = await ui.instantiateImageCodec(
        widget.albumArtBytes!,
        targetWidth: 128,
        targetHeight: 128,
        allowUpscaling: false,
      );
      final ui.FrameInfo frameInfo = await codec.getNextFrame();
      final ui.Image rawImage = frameInfo.image;
      if (!mounted || gen != _artworkGeneration) {
        rawImage.dispose();
        return;
      }

      final ui.Image vibrant = await _createVibrantHighlightSafeImage(rawImage);
      rawImage.dispose();
      if (!mounted || gen != _artworkGeneration) {
        vibrant.dispose();
        return;
      }

      final sigma = SettingsService().blurIntensity.value;
      final ui.Image blurredImage = await _preBlurFromVibrant(vibrant, sigma);
      if (!mounted || gen != _artworkGeneration || blurGen != _blurGeneration) {
        vibrant.dispose();
        blurredImage.dispose();
        return;
      }

      final oldVibrant = _cachedVibrantImage;
      _cachedVibrantImage = vibrant;
      oldVibrant?.dispose();

      // IMPORTANT: set fade to 0 BEFORE updating images in setState,
      // so the painter never sees the new image at full opacity for a frame.
      _fadeController.value = 0.0;

      final oldPrevious = _previousImage;
      setState(() {
        _previousImage = _currentImage;
        _currentImage = blurredImage;
      });
      oldPrevious?.dispose();

      // Smooth ease-out crossfade
      _fadeController.forward(from: 0.0).then((_) {
        if (mounted) {
          final done = _previousImage;
          if (done != null) {
            setState(() => _previousImage = null);
            done.dispose();
          }
        }
      });
    } catch (e) {
      // Keep the last good image to avoid random interim colors.
    }
  }

  @override
  Widget build(BuildContext context) {
    return RepaintBoundary(
      child: Stack(
        fit: StackFit.expand,
        children: [
          LayoutBuilder(
            builder: (context, constraints) {
              if (constraints.maxWidth <= 0 || constraints.maxHeight <= 0) {
                return const SizedBox.shrink();
              }
              return ValueListenableBuilder<double>(
                valueListenable: SettingsService().blurIntensity,
                builder: (context, sigma, _) {
                  // Because Gaussian-blurred colors have no sharp edges,
                  // rendering at 0.30x scale (~9% of pixels) and upscaling via
                  // hardware bilinear filtering looks identical at ~11x lower
                  // fragment shader cost. Keep 1:1 if blur is nearly disabled.
                  final scale = sigma >= 1.5 ? 0.30 : 1.0;
                  final paintSize = Size(
                    (constraints.maxWidth * scale).clamp(48.0, constraints.maxWidth),
                    (constraints.maxHeight * scale).clamp(48.0, constraints.maxHeight),
                  );
                  return SizedBox.expand(
                    child: FittedBox(
                      fit: BoxFit.fill,
                      child: AnimatedBuilder(
                        animation: _fadeController,
                        builder: (context, child) {
                          return CustomPaint(
                            size: paintSize,
                            painter: _ArtworkBackgroundPainter(
                              animation: _motionVersion,
                              currentImage: _currentImage,
                              previousImage: _previousImage,
                              crossfade: _fadeController.value,
                              drift: _drift,
                            ),
                          );
                        },
                      ),
                    ),
                  );
                },
              );
            },
          ),
          // Subtle contrast vignette: keeps the center colors glowing while
          // giving top/bottom dimmed lyrics lines extra contrast.
          const IgnorePointer(
            child: DecoratedBox(
              decoration: BoxDecoration(
                gradient: LinearGradient(
                  begin: Alignment.topCenter,
                  end: Alignment.bottomCenter,
                  colors: [
                    Color(0x2E000000),
                    Color(0x0A000000),
                    Color(0x0A000000),
                    Color(0x32000000),
                  ],
                  stops: [0.0, 0.28, 0.72, 1.0],
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }
}

/// Independent smooth random wander + rotation state for one background layer.
@visibleForTesting
class BackgroundLayerDrift {
  final math.Random _rng;

  /// Normalized pan coordinates strictly bounded to the unit disk (`nx^2 + ny^2 <= 1`).
  double nx;
  double ny;
  double _vx;
  double _vy;
  double _targetX;
  double _targetY;
  double _moveRetargetIn;

  /// Current rotation angle (radians) and angular velocity (rad/s).
  double angle;
  double omega;
  double _targetOmega;
  double _spinRetargetIn;

  /// Scale breathing factor strictly >= 1.0 so corners remain covered.
  double breath;
  double _targetBreath;
  double _breathRetargetIn;

  BackgroundLayerDrift({
    required math.Random rng,
    required this.nx,
    required this.ny,
    required double vx,
    required double vy,
    required double targetX,
    required double targetY,
    required double moveRetargetIn,
    required this.angle,
    required this.omega,
    required double targetOmega,
    required double spinRetargetIn,
    required this.breath,
    required double targetBreath,
    required double breathRetargetIn,
  })  : _rng = rng,
        _vx = vx,
        _vy = vy,
        _targetX = targetX,
        _targetY = targetY,
        _moveRetargetIn = moveRetargetIn,
        _targetOmega = targetOmega,
        _spinRetargetIn = spinRetargetIn,
        _targetBreath = targetBreath,
        _breathRetargetIn = breathRetargetIn;

  factory BackgroundLayerDrift.random(
    math.Random rng, {
    double minBreath = 1.0,
    double maxBreath = 1.18,
  }) {
    final startAngle = rng.nextDouble() * math.pi * 2;
    final startOmega = _pickRandomOmega(rng);
    final startPos = _pickDiskPoint(rng, 0.7);
    final firstTarget = _pickDiskPoint(rng, 0.94);
    final b0 = _lerp(minBreath, maxBreath, rng.nextDouble());
    return BackgroundLayerDrift(
      rng: rng,
      nx: startPos.$1,
      ny: startPos.$2,
      vx: 0.0,
      vy: 0.0,
      targetX: firstTarget.$1,
      targetY: firstTarget.$2,
      moveRetargetIn: 1.5 + rng.nextDouble() * 3.5,
      angle: startAngle,
      omega: startOmega,
      targetOmega: _pickRandomOmega(rng),
      spinRetargetIn: 2.5 + rng.nextDouble() * 4.5,
      breath: b0,
      targetBreath: _lerp(minBreath, maxBreath, rng.nextDouble()),
      breathRetargetIn: 2.0 + rng.nextDouble() * 4.0,
    );
  }

  static (double, double) _pickDiskPoint(math.Random rng, double maxRadius) {
    final theta = rng.nextDouble() * math.pi * 2;
    final radius = math.sqrt(rng.nextDouble()) * maxRadius;
    return (math.cos(theta) * radius, math.sin(theta) * radius);
  }

  static double _pickRandomOmega(math.Random rng) {
    // Independently choose CW (+) or CCW (-) rotation direction & organic speed.
    final dir = rng.nextBool() ? 1.0 : -1.0;
    return dir * (0.14 + rng.nextDouble() * 0.28);
  }

  static double _lerp(double a, double b, double t) => a + (b - a) * t;

  void step(
    double dt, {
    double minBreath = 1.0,
    double maxBreath = 1.18,
  }) {
    if (dt <= 0) return;

    _moveRetargetIn -= dt;
    if (_moveRetargetIn <= 0 ||
        ((_targetX - nx) * (_targetX - nx) + (_targetY - ny) * (_targetY - ny)) <
            0.04) {
      final next = _pickDiskPoint(_rng, 0.94);
      _targetX = next.$1;
      _targetY = next.$2;
      _moveRetargetIn = 2.6 + _rng.nextDouble() * 3.8;
    }

    _spinRetargetIn -= dt;
    if (_spinRetargetIn <= 0) {
      _targetOmega = _pickRandomOmega(_rng);
      _spinRetargetIn = 3.2 + _rng.nextDouble() * 4.8;
    }

    _breathRetargetIn -= dt;
    if (_breathRetargetIn <= 0) {
      _targetBreath = _lerp(minBreath, maxBreath, _rng.nextDouble());
      _breathRetargetIn = 2.8 + _rng.nextDouble() * 4.2;
    }

    // Smooth critically-damped-style steering toward random target waypoint.
    const desiredSpeed = 0.28;
    final dx = _targetX - nx;
    final dy = _targetY - ny;
    final dist = math.sqrt(dx * dx + dy * dy);
    final desiredVx = dist > 1e-4 ? (dx / dist) * desiredSpeed : 0.0;
    final desiredVy = dist > 1e-4 ? (dy / dist) * desiredSpeed : 0.0;

    final velBlend = 1.0 - math.exp(-dt * 1.15);
    _vx += (desiredVx - _vx) * velBlend;
    _vy += (desiredVy - _vy) * velBlend;

    nx += _vx * dt;
    ny += _vy * dt;

    // Hard geometric invariant: keep (nx, ny) strictly on the unit disk so
    // center + offset * panBudget never exits the guaranteed cover margin.
    final r2 = nx * nx + ny * ny;
    if (r2 > 1.0) {
      final r = math.sqrt(r2);
      nx /= r;
      ny /= r;
      final radialDot = _vx * nx + _vy * ny;
      if (radialDot > 0) {
        _vx -= 1.5 * radialDot * nx;
        _vy -= 1.5 * radialDot * ny;
      }
    }

    final spinBlend = 1.0 - math.exp(-dt * 0.65);
    omega += (_targetOmega - omega) * spinBlend;
    angle = (angle + omega * dt) % (math.pi * 2);

    final breathBlend = 1.0 - math.exp(-dt * 0.85);
    breath = (breath + (_targetBreath - breath) * breathBlend)
        .clamp(minBreath, maxBreath)
        .toDouble();
  }
}

/// Holds independent random wander/rotation state for each painted image layer.
@visibleForTesting
class BackgroundDriftState {
  final BackgroundLayerDrift primary;
  final BackgroundLayerDrift secondary;
  final BackgroundLayerDrift accent;

  BackgroundDriftState({
    required this.primary,
    required this.secondary,
    required this.accent,
  });

  factory BackgroundDriftState.random([math.Random? rng]) {
    final random = rng ?? math.Random();
    return BackgroundDriftState(
      primary: BackgroundLayerDrift.random(
        math.Random(random.nextInt(1 << 30)),
        minBreath: 1.0,
        maxBreath: 1.12,
      ),
      secondary: BackgroundLayerDrift.random(
        math.Random(random.nextInt(1 << 30)),
        minBreath: 1.04,
        maxBreath: 1.18,
      ),
      accent: BackgroundLayerDrift.random(
        math.Random(random.nextInt(1 << 30)),
        minBreath: 1.12,
        maxBreath: 1.26,
      ),
    );
  }

  void step(double dt) {
    primary.step(dt, minBreath: 1.0, maxBreath: 1.12);
    secondary.step(dt, minBreath: 1.04, maxBreath: 1.18);
    accent.step(dt, minBreath: 1.12, maxBreath: 1.26);
  }
}

/// Computes the guaranteed-cover center translation, angle, and uniform scale
/// magnitude for one background image layer so no screen corner can ever fall
/// outside the rotated image bounds.
@visibleForTesting
({Offset translation, double scale, double angle}) computeBackgroundLayerPose({
  required Size size,
  required double imgWidth,
  required double imgHeight,
  required BackgroundLayerDrift layer,
}) {
  final minImgDim = math.min(imgWidth, imgHeight);
  final coverRadius =
      math.sqrt(size.width * size.width + size.height * size.height) / 2;
  const safety = 1.10;
  final panBudget = coverRadius * 0.24;
  final neededRadius = coverRadius * safety + panBudget;
  final baseScale = (neededRadius * 2) / minImgDim;

  // Clamp normalized coordinates defensively in case external callers pass state.
  var nx = layer.nx;
  var ny = layer.ny;
  final mag = math.sqrt(nx * nx + ny * ny);
  if (mag > 1.0) {
    nx /= mag;
    ny /= mag;
  }

  return (
    translation: Offset(
      size.width / 2 + nx * panBudget,
      size.height / 2 + ny * panBudget,
    ),
    scale: baseScale * math.max(1.0, layer.breath),
    angle: layer.angle,
  );
}

class _ArtworkBackgroundPainter extends CustomPainter {
  final ValueListenable<int> animation;
  final ui.Image? currentImage;
  final ui.Image? previousImage;
  final double crossfade;
  final BackgroundDriftState drift;

  final Paint _layerPaint = Paint()
    ..filterQuality = FilterQuality.low
    ..isAntiAlias = false;

  final Paint _accentPaint = Paint()
    ..filterQuality = FilterQuality.low
    ..isAntiAlias = false
    ..blendMode = BlendMode.plus;

  final Paint _fallbackPaint = Paint()..color = const Color(0xFF0A0A0A);

  _ArtworkBackgroundPainter({
    required this.animation,
    required this.currentImage,
    required this.previousImage,
    required this.crossfade,
    required this.drift,
  }) : super(repaint: animation);

  @override
  void paint(Canvas canvas, Size size) {
    final hasCurrent = currentImage != null;
    final hasPrevious = previousImage != null;

    if (!hasCurrent && !hasPrevious) {
      canvas.drawRect(Offset.zero & size, _fallbackPaint);
      return;
    }

    canvas.save();
    canvas.clipRect(Offset.zero & size);

    if (hasPrevious && crossfade < 1.0) {
      _drawImage(canvas, size, previousImage!, (1.0 - crossfade).clamp(0.0, 1.0));
    }

    if (hasCurrent) {
      final opacity = hasPrevious ? crossfade.clamp(0.0, 1.0) : 1.0;
      _drawImage(canvas, size, currentImage!, opacity);
    }

    canvas.restore();
  }

  void _paintLayer(
    Canvas canvas,
    Size size,
    ui.Image image,
    BackgroundLayerDrift layer,
    Paint paint, {
    double scaleXSign = 1.0,
    double scaleYSign = 1.0,
  }) {
    final imgW = image.width.toDouble();
    final imgH = image.height.toDouble();
    if (size.isEmpty || imgW <= 0 || imgH <= 0) return;

    final pose = computeBackgroundLayerPose(
      size: size,
      imgWidth: imgW,
      imgHeight: imgH,
      layer: layer,
    );

    canvas.save();
    canvas.translate(pose.translation.dx, pose.translation.dy);
    canvas.rotate(pose.angle);
    canvas.scale(pose.scale * scaleXSign, pose.scale * scaleYSign);
    canvas.translate(-imgW / 2, -imgH / 2);
    canvas.drawImage(image, Offset.zero, paint);
    canvas.restore();
  }

  void _drawImage(Canvas canvas, Size size, ui.Image image, double opacity) {
    // Base randomly drifting & rotating layer
    _layerPaint.color = Color.fromRGBO(255, 255, 255, opacity);
    _paintLayer(canvas, size, image, drift.primary, _layerPaint);

    // Independently drifting, mirrored, & randomly rotating second layer
    _layerPaint.color =
        Color.fromRGBO(255, 255, 255, (opacity * 0.48).clamp(0.0, 1.0));
    _paintLayer(
      canvas,
      size,
      image,
      drift.secondary,
      _layerPaint,
      scaleXSign: -1.0,
    );

    // Hardware-blended chromatic accent layer (also strictly bounds-covered)
    _accentPaint.color =
        Color.fromRGBO(255, 255, 255, (opacity * 0.18).clamp(0.0, 1.0));
    _paintLayer(
      canvas,
      size,
      image,
      drift.accent,
      _accentPaint,
      scaleYSign: -1.0,
    );
  }

  @override
  bool shouldRepaint(covariant _ArtworkBackgroundPainter oldDelegate) {
    return oldDelegate.animation != animation ||
        oldDelegate.currentImage != currentImage ||
        oldDelegate.previousImage != previousImage ||
        oldDelegate.crossfade != crossfade ||
        oldDelegate.drift != drift;
  }
}

/// Top-level isolate worker that applies adaptive smart vibrance, shadow color
/// lift, and highlight protection on a 128x128 RGBA image without stalling UI.
Uint8List _processVibrantRgbaBytes(Uint8List pixels) {
  final pixelCount = pixels.length ~/ 4;

  double totalLuma = 0.0;
  double totalChroma = 0.0;
  double maxChromaSeen = 0.0;
  for (int i = 0; i < pixels.length; i += 4) {
    final r = pixels[i] / 255.0;
    final g = pixels[i + 1] / 255.0;
    final b = pixels[i + 2] / 255.0;
    totalLuma += _luma(r, g, b);
    final maxc = r > g ? (r > b ? r : b) : (g > b ? g : b);
    final minc = r < g ? (r < b ? r : b) : (g < b ? g : b);
    final c = maxc - minc;
    totalChroma += c;
    if (c > maxChromaSeen) maxChromaSeen = c;
  }

  final avgLuma = pixelCount > 0 ? totalLuma / pixelCount : 0.3;
  final avgChroma = pixelCount > 0 ? totalChroma / pixelCount : 0.2;
  final brightFactor = _smoothstep(0.22, 0.65, avgLuma);
  final darkFactor = 1.0 - _smoothstep(0.08, 0.35, avgLuma);
  final mutedFactor = 1.0 - _smoothstep(0.06, 0.34, avgChroma);
  final isMonochromeCover = avgChroma < 0.032 && maxChromaSeen < 0.09;
  final lumaCeiling = _lerpDouble(0.68, 0.55, brightFactor);

  for (int i = 0; i < pixels.length; i += 4) {
    final or = pixels[i] / 255.0;
    final og = pixels[i + 1] / 255.0;
    final ob = pixels[i + 2] / 255.0;

    final luma = _luma(or, og, ob);
    final maxc = or > og ? (or > ob ? or : ob) : (og > ob ? og : ob);
    final minc = or < og ? (or < ob ? or : ob) : (og < ob ? og : ob);
    final chroma = maxc - minc;

    if (isMonochromeCover) {
      // Preserve clean grayscale / sepia monochrome covers without artificial tint.
      final target = _compressHighlights(_midtoneContrast(luma, 0.22), 0.28, lumaCeiling);
      final scale = luma > 1e-5 ? target / luma : 0.0;
      pixels[i] = (_clamp01(or * scale) * 255).round();
      pixels[i + 1] = (_clamp01(og * scale) * 255).round();
      pixels[i + 2] = (_clamp01(ob * scale) * 255).round();
      continue;
    }

    // Protect deep blacks and pure paper whites, while letting colored shadows
    // wake up softly rather than crushing to flat dark gray.
    final toneProtect = _smoothstep(0.015, 0.09, luma) *
        (1.0 - _smoothstep(0.88, 0.97, luma));
    final colorProtect = _smoothstep(0.018, 0.09, chroma);
    final protect = toneProtect * colorProtect;

    // Smart vibrance: muted/dark/pastel covers get up to ~3.2x boost on faint hues;
    // already vivid neon covers get a cleaner ~1.7x polish so colors never clip.
    final dynamicBoost = 2.0 + 0.95 * mutedFactor + 0.40 * brightFactor;
    final baseSatLift = 0.24 + 0.22 * mutedFactor;
    final vibrance = 1.0 + (dynamicBoost * (1.0 - chroma) + baseSatLift) * protect;

    var r = _clamp01(luma + (or - luma) * vibrance);
    var g = _clamp01(luma + (og - luma) * vibrance);
    var b = _clamp01(luma + (ob - luma) * vibrance);

    final newLuma = _luma(r, g, b);
    if (newLuma > 1e-5) {
      final scale = luma / newLuma;
      r = _clamp01(r * scale);
      g = _clamp01(g * scale);
      b = _clamp01(b * scale);
    }

    // Gentle shadow-color luminance lift on dark covers so rich blues/reds/greens glow.
    var workingLuma = luma;
    if (darkFactor > 0.01 && protect > 0.01) {
      final lifted = math.pow(_clamp01(luma), 0.80).toDouble();
      workingLuma = _lerpDouble(luma, lifted, darkFactor * protect * 0.65);
    }

    final contrasted = _midtoneContrast(workingLuma, 0.38 * protect);
    final targetLuma = _compressHighlights(contrasted, 0.28, lumaCeiling);
    if (luma > 1e-5) {
      final scale = targetLuma / luma;
      r = _clamp01(r * scale);
      g = _clamp01(g * scale);
      b = _clamp01(b * scale);
    }

    pixels[i] = (_clamp01(r) * 255).round();
    pixels[i + 1] = (_clamp01(g) * 255).round();
    pixels[i + 2] = (_clamp01(b) * 255).round();
  }

  return pixels;
}

double _compressHighlights(double x, double knee, double ceiling) {
  if (x <= knee) return x;
  final headroom = (ceiling - knee).clamp(0.05, 1.0);
  final normalized = ((x - knee) / (1.0 - knee)).clamp(0.0, 1.0);
  final compressed = 1.0 - math.pow(1.0 - normalized, 2.2);
  return knee + headroom * compressed;
}

double _luma(double r, double g, double b) {
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

double _clamp01(double value) => value.clamp(0.0, 1.0).toDouble();

double _lerpDouble(double a, double b, double t) => a + (b - a) * t;

double _smoothstep(double edge0, double edge1, double x) {
  final t = _clamp01((x - edge0) / (edge1 - edge0));
  return t * t * (3.0 - 2.0 * t);
}

double _midtoneContrast(double x, double amount) {
  if (amount <= 0) return x;
  final curved = x * x * (3.0 - 2.0 * x);
  return _lerpDouble(x, curved, amount.clamp(0.0, 1.0));
}
