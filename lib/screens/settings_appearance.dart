import 'package:flutter/material.dart';

import '../core/font_fallbacks.dart';
import '../core/settings_route.dart';
import '../services/settings_service.dart';
import '../widgets/settings_ui.dart';
import 'settings_background.dart';

class AppearanceSettingsScreen extends StatelessWidget {
  /// Hosted inside the desktop settings pane, which supplies its own title, so
  /// the section drops its back-arrow AppBar cleanly.
  final bool embedded;

  const AppearanceSettingsScreen({super.key, this.embedded = false});

  String _styleLabel(BackgroundStyle style) {
    switch (style) {
      case BackgroundStyle.spinningBlur:
        return 'Dynamic Blur';
      case BackgroundStyle.acrylic:
        return 'Acrylic Texture';
      case BackgroundStyle.staticColor:
        return 'Static Color';
    }
  }

  @override
  Widget build(BuildContext context) {
    final settings = SettingsService();

    return SettingsScaffold(
      title: 'Appearance',
      embedded: embedded,
      children: [
        const SettingsSectionHeader('Background & Artwork'),
        SettingsGroup(
          children: [
            ValueListenableBuilder<BackgroundStyle>(
              valueListenable: settings.backgroundStyle,
              builder: (context, style, _) {
                return SettingsRow(
                  title: 'Background Style',
                  subtitle: 'Customize the lyrics background atmosphere',
                  icon: Icons.wallpaper_rounded,
                  iconColor: const Color(0xFFAB7DF8),
                  trailing: Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Text(
                        _styleLabel(style),
                        style: TextStyle(
                          fontFamily: 'Display',
                          fontFamilyFallback: kGlobalFontFallbacks,
                          fontSize: 13,
                          fontWeight: FontWeight.w500,
                          color: Colors.white.withValues(alpha: 0.48),
                        ),
                      ),
                      const SizedBox(width: 4),
                      const Icon(
                        Icons.chevron_right_rounded,
                        color: Colors.white24,
                      ),
                    ],
                  ),
                  onTap: () => Navigator.of(context).push(
                    buildSettingsRoute(const BackgroundSettingsScreen()),
                  ),
                );
              },
            ),
            ValueListenableBuilder<bool>(
              valueListenable: settings.animatedArtworkEnabled,
              builder: (context, enabled, _) {
                return SettingsToggleRow(
                  title: 'Animated Artwork',
                  subtitle: 'Play looping motion artwork when available',
                  icon: Icons.play_circle_outline_rounded,
                  iconColor: const Color(0xFFFF5E7E),
                  showBeta: true,
                  value: enabled,
                  onChanged: (val) => settings.animatedArtworkEnabled.value = val,
                );
              },
            ),
            ValueListenableBuilder<bool>(
              valueListenable: settings.showBackgroundInFullScreenArtwork,
              builder: (context, enabled, _) {
                return SettingsToggleRow(
                  title: 'Full Screen Background',
                  subtitle: 'Show ambient background behind full-screen artwork',
                  icon: Icons.layers_outlined,
                  iconColor: const Color(0xFF4CC9F0),
                  value: enabled,
                  onChanged: (val) =>
                      settings.showBackgroundInFullScreenArtwork.value = val,
                );
              },
            ),
          ],
        ),
        const SettingsSectionHeader('Performance'),
        SettingsGroup(
          children: [
            ValueListenableBuilder<bool>(
              valueListenable: settings.performanceModeEnabled,
              builder: (context, enabled, _) {
                return SettingsToggleRow(
                  title: 'Performance Mode',
                  subtitle: 'Use static backdrop & simplify fades to save battery',
                  icon: Icons.bolt_rounded,
                  iconColor: const Color(0xFFFFB74D),
                  value: enabled,
                  onChanged: (val) => settings.performanceModeEnabled.value = val,
                );
              },
            ),
          ],
        ),
      ],
    );
  }
}
