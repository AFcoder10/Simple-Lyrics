import 'package:flutter/material.dart';

import '../services/settings_service.dart';
import '../widgets/settings_ui.dart';

class ImmersiveEffectsSettingsScreen extends StatelessWidget {
  /// See [AppearanceSettingsScreen.embedded].
  final bool embedded;

  const ImmersiveEffectsSettingsScreen({super.key, this.embedded = false});

  @override
  Widget build(BuildContext context) {
    final settings = SettingsService();

    return SettingsScaffold(
      title: 'Immersive Effects',
      embedded: embedded,
      children: [
        const SettingsSectionHeader('Motion & Depth'),
        ValueListenableBuilder<bool>(
          valueListenable: settings.parallaxEnabled,
          builder: (context, enabled, _) {
            return SettingsGroup(
              children: [
                SettingsToggleRow(
                  title: '3D Parallax',
                  subtitle: 'Smooth floating depth reacting to tilt or pointer',
                  icon: Icons.unfold_more_rounded,
                  iconColor: const Color(0xFF4CC9F0),
                  value: enabled,
                  onChanged: (val) => settings.parallaxEnabled.value = val,
                ),
                AnimatedSwitcher(
                  duration: const Duration(milliseconds: 220),
                  reverseDuration: const Duration(milliseconds: 170),
                  switchInCurve: Curves.easeOutCubic,
                  switchOutCurve: Curves.easeInCubic,
                  layoutBuilder: (currentChild, previousChildren) {
                    return Stack(
                      alignment: Alignment.topCenter,
                      children: [
                        ...previousChildren,
                        ?currentChild,
                      ],
                    );
                  },
                  transitionBuilder: (child, animation) {
                    return ClipRect(
                      child: AnimatedBuilder(
                        animation: animation,
                        child: FadeTransition(opacity: animation, child: child),
                        builder: (context, inner) {
                          return Align(
                            alignment: Alignment.topCenter,
                            heightFactor: animation.value.clamp(0.0, 1.0),
                            child: inner,
                          );
                        },
                      ),
                    );
                  },
                  child: enabled
                      ? ValueListenableBuilder<double>(
                          key: const ValueKey('parallax_slider'),
                          valueListenable: settings.parallaxStrength,
                          builder: (context, value, _) {
                            return SettingsSliderRow(
                              label: 'Parallax Strength',
                              icon: Icons.speed_rounded,
                              iconColor: const Color(0xFFAB7DF8),
                              value: value,
                              min: 0.6,
                              max: 1.4,
                              divisions: 8,
                              badgeWidth: 74,
                              formattedValue: _strengthLabel(value),
                              onChanged: (next) =>
                                  settings.parallaxStrength.value = next,
                            );
                          },
                        )
                      : const SizedBox.shrink(key: ValueKey('parallax_off')),
                ),
              ],
            );
          },
        ),
        const SettingsInfoNote(
          'Tilts the lyrics plane gently in 3D space using device motion on phones or cursor position on desktop.',
        ),
      ],
    );
  }

  String _strengthLabel(double value) {
    if (value < 0.82) return 'Subtle';
    if (value > 1.18) return 'Strong';
    return 'Medium';
  }
}
