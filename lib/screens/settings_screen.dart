import 'package:flutter/material.dart';
import 'package:package_info_plus/package_info_plus.dart';

import '../core/font_fallbacks.dart';
import '../core/settings_route.dart';
import '../services/media_session_service.dart';
import '../services/update_service.dart';
import '../widgets/settings_ui.dart';
import 'settings_appearance.dart';
import 'settings_haptics.dart';
import 'settings_immersive.dart';
import 'settings_lyrics.dart';
import 'settings_storage.dart';

class SettingsScreen extends StatefulWidget {
  final MediaSessionService service;

  const SettingsScreen({super.key, required this.service});

  @override
  State<SettingsScreen> createState() => _SettingsScreenState();
}

class _SettingsScreenState extends State<SettingsScreen> {
  bool _isCheckingForUpdate = false;
  late final Future<PackageInfo> _packageInfoFuture = PackageInfo.fromPlatform();

  Future<void> _checkForUpdate() async {
    setState(() => _isCheckingForUpdate = true);
    await UpdateService.checkAndShowUpdate(context, silent: false);
    if (mounted) {
      setState(() => _isCheckingForUpdate = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return SettingsScaffold(
      title: 'Settings',
      useCloseButton: true,
      children: [
        const SettingsSectionHeader('Experience'),
        SettingsGroup(
          children: [
            SettingsRow(
              title: 'Appearance',
              subtitle: 'Background atmosphere and visuals',
              icon: Icons.palette_rounded,
              iconColor: const Color(0xFFAB7DF8),
              trailing: const Icon(Icons.chevron_right_rounded, color: Colors.white24),
              onTap: () => Navigator.of(context)
                  .push(buildSettingsRoute(const AppearanceSettingsScreen())),
            ),
            SettingsRow(
              title: 'Lyrics',
              subtitle: 'Font size, timing offset, and romanization',
              icon: Icons.library_music_rounded,
              iconColor: const Color(0xFFFF5E7E),
              trailing: const Icon(Icons.chevron_right_rounded, color: Colors.white24),
              onTap: () => Navigator.of(context)
                  .push(buildSettingsRoute(const LyricsSettingsScreen())),
            ),
            SettingsRow(
              title: 'Immersive Effects',
              subtitle: '3D parallax and motion response',
              icon: Icons.blur_on_rounded,
              iconColor: const Color(0xFF4CC9F0),
              trailing: const Icon(Icons.chevron_right_rounded, color: Colors.white24),
              onTap: () => Navigator.of(context)
                  .push(buildSettingsRoute(const ImmersiveEffectsSettingsScreen())),
            ),
            SettingsRow(
              title: 'Haptics',
              subtitle: 'Intensity and word-level vibrations',
              icon: Icons.vibration_rounded,
              iconColor: const Color(0xFFFFB74D),
              trailing: const Icon(Icons.chevron_right_rounded, color: Colors.white24),
              onTap: () => Navigator.of(context)
                  .push(buildSettingsRoute(const HapticSettingsScreen())),
            ),
          ],
        ),
        const SettingsSectionHeader('System'),
        SettingsGroup(
          children: [
            SettingsRow(
              title: 'Storage & Cache',
              subtitle: 'Manage saved lyrics and artwork',
              icon: Icons.storage_rounded,
              iconColor: const Color(0xFF2EC4B6),
              trailing: const Icon(Icons.chevron_right_rounded, color: Colors.white24),
              onTap: () => Navigator.of(context).push(
                buildSettingsRoute(
                  StorageCacheSettingsScreen(service: widget.service),
                ),
              ),
            ),
            SettingsRow(
              title: 'Check for Updates',
              subtitle: 'Download the latest features and fixes',
              icon: Icons.system_update_rounded,
              iconColor: kSettingsAccent,
              onTap: _isCheckingForUpdate ? null : _checkForUpdate,
              trailing: _isCheckingForUpdate
                  ? const SizedBox(
                      width: 20,
                      height: 20,
                      child: CircularProgressIndicator(
                        strokeWidth: 2,
                        valueColor: AlwaysStoppedAnimation<Color>(Colors.white54),
                      ),
                    )
                  : const Icon(Icons.refresh_rounded, color: Colors.white24),
            ),
          ],
        ),
        const SizedBox(height: 18),
        Center(
          child: FutureBuilder<PackageInfo>(
            future: _packageInfoFuture,
            builder: (context, snapshot) {
              final version = snapshot.hasData ? snapshot.data!.version : '…';
              return Text(
                'Simple Lyrics v$version',
                style: TextStyle(
                  fontFamily: 'Display',
                  fontFamilyFallback: kGlobalFontFallbacks,
                  color: Colors.white.withValues(alpha: 0.25),
                  fontSize: 12,
                  fontWeight: FontWeight.w500,
                ),
              );
            },
          ),
        ),
      ],
    );
  }
}
