import 'dart:math' as math;
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:simple_lyrics/widgets/spinning_blur_background.dart';

void main() {
  /// Inverts the canvas transform on a viewport point back into image pixel
  /// coordinates `[0, imgWidth] x [0, imgHeight]`.
  Offset inverseTransformCorner({
    required Offset corner,
    required Offset translation,
    required double angle,
    required double scale,
    required double scaleXSign,
    required double scaleYSign,
    required double imgWidth,
    required double imgHeight,
  }) {
    final dx = corner.dx - translation.dx;
    final dy = corner.dy - translation.dy;
    final cosA = math.cos(-angle);
    final sinA = math.sin(-angle);
    final rx = dx * cosA - dy * sinA;
    final ry = dx * sinA + dy * cosA;
    final ux = rx / (scale * scaleXSign) + imgWidth / 2;
    final uy = ry / (scale * scaleYSign) + imgHeight / 2;
    return Offset(ux, uy);
  }

  test('all background layers cover all viewport corners with zero out-of-bounds across long random walk', () {
    final viewports = <Size>[
      const Size(360, 780),
      const Size(108, 234),
      const Size(1920, 1080),
      const Size(2560, 800),
      const Size(500, 500),
    ];
    final images = <(double, double)>[
      (128, 128),
      (160, 90),
      (90, 160),
    ];

    final drift = BackgroundDriftState.random(math.Random(42));
    for (var step = 0; step < 3000; step++) {
      drift.step(0.05);

      for (final layer in [drift.primary, drift.secondary, drift.accent]) {
        expect(
          layer.nx * layer.nx + layer.ny * layer.ny,
          lessThanOrEqualTo(1.0 + 1e-9),
        );
      }

      for (final size in viewports) {
        final corners = <Offset>[
          Offset.zero,
          Offset(size.width, 0),
          Offset(0, size.height),
          Offset(size.width, size.height),
        ];
        for (final (imgW, imgH) in images) {
          for (final entry in [
            (drift.primary, 1.0, 1.0),
            (drift.secondary, -1.0, 1.0),
            (drift.accent, 1.0, -1.0),
          ]) {
            final pose = computeBackgroundLayerPose(
              size: size,
              imgWidth: imgW,
              imgHeight: imgH,
              layer: entry.$1,
            );
            for (final corner in corners) {
              final imgPt = inverseTransformCorner(
                corner: corner,
                translation: pose.translation,
                angle: pose.angle,
                scale: pose.scale,
                scaleXSign: entry.$2,
                scaleYSign: entry.$3,
                imgWidth: imgW,
                imgHeight: imgH,
              );
              expect(imgPt.dx, greaterThanOrEqualTo(0.0));
              expect(imgPt.dx, lessThanOrEqualTo(imgW));
              expect(imgPt.dy, greaterThanOrEqualTo(0.0));
              expect(imgPt.dy, lessThanOrEqualTo(imgH));
            }
          }
        }
      }
    }
  });

  test('layers rotate and drift independently across both clockwise and counter-clockwise directions', () {
    final drift = BackgroundDriftState.random(math.Random(7));
    var sawPrimaryCw = false;
    var sawPrimaryCcw = false;
    var sawSecondaryCw = false;
    var sawSecondaryCcw = false;
    var positionDiffMax = 0.0;

    for (var i = 0; i < 1200; i++) {
      drift.step(0.05);
      if (drift.primary.omega > 0.05) sawPrimaryCw = true;
      if (drift.primary.omega < -0.05) sawPrimaryCcw = true;
      if (drift.secondary.omega > 0.05) sawSecondaryCw = true;
      if (drift.secondary.omega < -0.05) sawSecondaryCcw = true;

      final dx = drift.primary.nx - drift.secondary.nx;
      final dy = drift.primary.ny - drift.secondary.ny;
      final diff = math.sqrt(dx * dx + dy * dy);
      if (diff > positionDiffMax) positionDiffMax = diff;
    }

    expect(sawPrimaryCw && sawPrimaryCcw, isTrue);
    expect(sawSecondaryCw && sawSecondaryCcw, isTrue);
    expect(positionDiffMax, greaterThan(0.5));
  });
}
