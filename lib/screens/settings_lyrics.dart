import 'package:flutter/material.dart';

import '../core/font_fallbacks.dart';
import '../services/settings_service.dart';
import '../widgets/settings_ui.dart';

/// Dedicated screen for lyrics typography, romanization, and sync offset.
class LyricsSettingsScreen extends StatelessWidget {
  /// See [AppearanceSettingsScreen.embedded].
  final bool embedded;

  const LyricsSettingsScreen({super.key, this.embedded = false});

  @override
  Widget build(BuildContext context) {
    final settings = SettingsService();

    return SettingsScaffold(
      title: 'Lyrics',
      embedded: embedded,
      children: [
        // Live typography preview
        const SettingsSectionHeader('Preview'),
        ValueListenableBuilder<double>(
          valueListenable: settings.lyricsFontSize,
          builder: (context, fontSize, _) {
            return Container(
              margin: const EdgeInsets.only(bottom: 18),
              padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 18),
              decoration: BoxDecoration(
                gradient: LinearGradient(
                  begin: Alignment.topLeft,
                  end: Alignment.bottomRight,
                  colors: [
                    const Color(0xFFFF5E7E).withValues(alpha: 0.14),
                    const Color(0xFF4CC9F0).withValues(alpha: 0.08),
                    Colors.white.withValues(alpha: 0.04),
                  ],
                ),
                borderRadius: BorderRadius.circular(20),
                border: Border.all(color: Colors.white.withValues(alpha: 0.09)),
              ),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  AnimatedDefaultTextStyle(
                    duration: const Duration(milliseconds: 160),
                    curve: Curves.easeOutCubic,
                    style: TextStyle(
                      fontFamily: 'Heavy',
                      fontFamilyFallback: kGlobalFontFallbacks,
                      fontSize: (fontSize * 0.72).clamp(16.0, 34.0),
                      fontWeight: const FontWeight(1000),
                      letterSpacing: -0.6,
                      color: Colors.white,
                      shadows: const [
                        Shadow(
                          color: Color(0x55FFFFFF),
                          blurRadius: 14,
                        ),
                      ],
                    ),
                    child: const Text('Dancing in the ambient glow'),
                  ),
                  const SizedBox(height: 6),
                  AnimatedDefaultTextStyle(
                    duration: const Duration(milliseconds: 160),
                    curve: Curves.easeOutCubic,
                    style: TextStyle(
                      fontFamily: 'Heavy',
                      fontFamilyFallback: kGlobalFontFallbacks,
                      fontSize: (fontSize * 0.68).clamp(15.0, 32.0),
                      fontWeight: const FontWeight(1000),
                      letterSpacing: -0.6,
                      color: Colors.white.withValues(alpha: 0.32),
                    ),
                    child: const Text('Every word lands right on beat'),
                  ),
                ],
              ),
            );
          },
        ),

        const SettingsSectionHeader('Display & Language'),
        SettingsGroup(
          children: [
            ValueListenableBuilder<double>(
              valueListenable: settings.lyricsFontSize,
              builder: (context, size, _) {
                return SettingsRow(
                  title: 'Font Size',
                  subtitle: 'Adjust the size of lyric lines',
                  icon: Icons.format_size_rounded,
                  iconColor: const Color(0xFFFF5E7E),
                  trailing: _StepperControl(
                    valueText: '${size.toInt()}',
                    canDecrement: size > 20,
                    canIncrement: size < 60,
                    onDecrement: () => settings.updateFontSize(-2),
                    onIncrement: () => settings.updateFontSize(2),
                  ),
                );
              },
            ),
            ValueListenableBuilder<bool>(
              valueListenable: settings.romanizationEnabled,
              builder: (context, enabled, _) {
                return SettingsToggleRow(
                  title: 'Romanization',
                  subtitle: 'Show transliterated lyrics (e.g. Hindi to Latin)',
                  icon: Icons.translate_rounded,
                  iconColor: const Color(0xFF4CC9F0),
                  value: enabled,
                  onChanged: (val) => settings.romanizationEnabled.value = val,
                );
              },
            ),
          ],
        ),

        const SettingsSectionHeader('Timing Synchronization'),
        SettingsGroup(
          children: [
            ValueListenableBuilder<int>(
              valueListenable: settings.lyricsOffsetMs,
              builder: (context, offset, _) {
                final formatted = offset > 0 ? '+$offset ms' : '$offset ms';
                return SettingsRow(
                  title: 'Lyrics Offset',
                  subtitle: 'Shift lyrics earlier or later in 50ms steps',
                  icon: Icons.speed_rounded,
                  iconColor: const Color(0xFFFFB74D),
                  trailing: _StepperControl(
                    valueText: formatted,
                    valueWidth: 68,
                    canDecrement: offset > -10000,
                    canIncrement: offset < 10000,
                    onDecrement: () {
                      if (offset > -10000) {
                        settings.lyricsOffsetMs.value = offset - 50;
                      }
                    },
                    onIncrement: () {
                      if (offset < 10000) {
                        settings.lyricsOffsetMs.value = offset + 50;
                      }
                    },
                  ),
                );
              },
            ),
            ValueListenableBuilder<int>(
              valueListenable: settings.lyricsOffsetMs,
              builder: (context, offset, _) {
                final canReset = offset != 0;
                return SettingsRow(
                  title: 'Reset Timing Offset',
                  subtitle: canReset
                      ? 'Restore default 0 ms synchronization'
                      : 'Already at 0 ms',
                  icon: Icons.restart_alt_rounded,
                  iconColor: Colors.white,
                  enabled: canReset,
                  onTap: canReset ? () => settings.lyricsOffsetMs.value = 0 : null,
                );
              },
            ),
          ],
        ),
      ],
    );
  }
}

class _StepperControl extends StatelessWidget {
  final String valueText;
  final double valueWidth;
  final bool canDecrement;
  final bool canIncrement;
  final VoidCallback onDecrement;
  final VoidCallback onIncrement;

  const _StepperControl({
    required this.valueText,
    this.valueWidth = 42,
    required this.canDecrement,
    required this.canIncrement,
    required this.onDecrement,
    required this.onIncrement,
  });

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(3),
      decoration: BoxDecoration(
        color: Colors.white.withValues(alpha: 0.06),
        borderRadius: BorderRadius.circular(11),
        border: Border.all(color: Colors.white.withValues(alpha: 0.07)),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          _StepperButton(
            icon: Icons.remove_rounded,
            enabled: canDecrement,
            onTap: onDecrement,
          ),
          SizedBox(
            width: valueWidth,
            child: AnimatedSwitcher(
              duration: const Duration(milliseconds: 120),
              switchInCurve: Curves.easeOutCubic,
              child: Text(
                valueText,
                key: ValueKey(valueText),
                textAlign: TextAlign.center,
                style: const TextStyle(
                  color: Colors.white,
                  fontSize: 13,
                  fontWeight: FontWeight.w700,
                  fontFeatures: [FontFeature.tabularFigures()],
                  fontFamily: 'Inter',
                  fontFamilyFallback: kGlobalFontFallbacks,
                ),
              ),
            ),
          ),
          _StepperButton(
            icon: Icons.add_rounded,
            enabled: canIncrement,
            onTap: onIncrement,
          ),
        ],
      ),
    );
  }
}

class _StepperButton extends StatelessWidget {
  final IconData icon;
  final bool enabled;
  final VoidCallback onTap;

  const _StepperButton({
    required this.icon,
    required this.enabled,
    required this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    return Material(
      type: MaterialType.transparency,
      child: InkWell(
        onTap: enabled ? onTap : null,
        borderRadius: BorderRadius.circular(8),
        child: AnimatedContainer(
          duration: const Duration(milliseconds: 140),
          padding: const EdgeInsets.all(5),
          decoration: BoxDecoration(
            color: Colors.white.withValues(alpha: enabled ? 0.09 : 0.02),
            borderRadius: BorderRadius.circular(8),
          ),
          child: Icon(
            icon,
            color: enabled ? Colors.white : Colors.white24,
            size: 17,
          ),
        ),
      ),
    );
  }
}
