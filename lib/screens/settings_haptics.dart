import 'package:flutter/material.dart';

import '../services/settings_service.dart';
import '../widgets/settings_ui.dart';

class HapticSettingsScreen extends StatelessWidget {
  /// See [AppearanceSettingsScreen.embedded].
  final bool embedded;

  const HapticSettingsScreen({super.key, this.embedded = false});

  @override
  Widget build(BuildContext context) {
    final settings = SettingsService();

    return SettingsScaffold(
      title: 'Haptics',
      embedded: embedded,
      children: [
        const SettingsSectionHeader('Tactile Feedback'),
        ValueListenableBuilder<bool>(
          valueListenable: settings.hapticLyricsEnabled,
          builder: (context, enabled, _) {
            return SettingsGroup(
              children: [
                SettingsToggleRow(
                  title: 'Haptic Feedback',
                  subtitle: 'Feel the rhythm through subtle vibrations',
                  icon: Icons.vibration_rounded,
                  iconColor: const Color(0xFFFFB74D),
                  value: enabled,
                  onChanged: (val) => settings.hapticLyricsEnabled.value = val,
                ),
                AnimatedSwitcher(
                  duration: const Duration(milliseconds: 240),
                  reverseDuration: const Duration(milliseconds: 180),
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
                  child: !enabled
                      ? const SizedBox.shrink(key: ValueKey('haptics_off'))
                      : Column(
                          key: const ValueKey('haptics_on'),
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            ValueListenableBuilder<double>(
                              valueListenable: settings.hapticIntensity,
                              builder: (context, intensity, _) {
                                return SettingsSliderRow(
                                  label: 'Haptic Intensity',
                                  icon: Icons.graphic_eq_rounded,
                                  iconColor: const Color(0xFF4CC9F0),
                                  value: intensity,
                                  min: 0.0,
                                  max: 1.0,
                                  formattedValue: '${(intensity * 100).round()}%',
                                  onChanged: (val) =>
                                      settings.hapticIntensity.value = val,
                                );
                              },
                            ),
                            Divider(
                              color: Colors.white.withValues(alpha: 0.07),
                              height: 1,
                              thickness: 1,
                              indent: 66,
                              endIndent: 16,
                            ),
                            ValueListenableBuilder<bool>(
                              valueListenable: settings.wordToWordHapticsEnabled,
                              builder: (context, wordEnabled, _) {
                                return SettingsToggleRow(
                                  title: 'Word-to-Word Vibration',
                                  subtitle: 'Pulse gently for each individual word',
                                  icon: Icons.text_fields_rounded,
                                  iconColor: const Color(0xFFFF5E7E),
                                  showBeta: true,
                                  value: wordEnabled,
                                  onChanged: (val) =>
                                      settings.wordToWordHapticsEnabled.value = val,
                                );
                              },
                            ),
                          ],
                        ),
                ),
              ],
            );
          },
        ),
        const SettingsInfoNote(
          'Also adds crisp magnetic ticks while manually scrolling through synced lines.',
        ),
      ],
    );
  }
}
