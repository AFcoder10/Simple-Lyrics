import 'package:flutter/material.dart';

import '../core/font_fallbacks.dart';
import '../core/settings_route.dart';
import '../models/media_state.dart';
import '../services/cache_service.dart';
import '../services/media_session_service.dart';
import '../widgets/settings_ui.dart';
import 'cache_screen.dart';
import 'cache_summary_screen.dart';

class StorageCacheSettingsScreen extends StatelessWidget {
  final MediaSessionService service;

  /// See [AppearanceSettingsScreen.embedded].
  final bool embedded;

  const StorageCacheSettingsScreen({
    super.key,
    required this.service,
    this.embedded = false,
  });

  @override
  Widget build(BuildContext context) {
    return SettingsScaffold(
      title: 'Storage & Cache',
      embedded: embedded,
      children: [
        const SettingsSectionHeader('Saved Library'),
        SettingsGroup(
          children: [
            SettingsRow(
              title: 'View Cache',
              subtitle: 'Search, sort, and manage saved songs',
              icon: Icons.folder_open_rounded,
              iconColor: const Color(0xFF2EC4B6),
              trailing: const Icon(Icons.chevron_right_rounded, color: Colors.white24),
              onTap: () => Navigator.of(context).push(
                buildSettingsRoute(CacheScreen(service: service)),
              ),
            ),
            FutureBuilder<_CacheSummary>(
              future: _loadCacheSummary(),
              builder: (context, snapshot) {
                final summary = snapshot.data;
                return SettingsRow(
                  title: 'Cache Summary',
                  subtitle: summary == null
                      ? 'Calculating saved lyrics and artwork…'
                      : '${summary.count} songs • ${_formatBytes(summary.sizeBytes)}',
                  icon: Icons.bar_chart_rounded,
                  iconColor: const Color(0xFFAB7DF8),
                  trailing: const Icon(Icons.chevron_right_rounded, color: Colors.white24),
                  onTap: () => Navigator.of(context).push(
                    buildSettingsRoute(const CacheSummaryScreen()),
                  ),
                );
              },
            ),
          ],
        ),
        const SettingsSectionHeader('Cleanup'),
        StreamBuilder<MediaState>(
          stream: service.mediaStateStream,
          builder: (context, snapshot) {
            final media = snapshot.data;
            final hasCurrent = media != null && !media.isEmpty;
            final currentKey =
                hasCurrent ? CacheService.makeKey(media.title, media.artist) : null;

            return SettingsGroup(
              children: [
                SettingsRow(
                  title: 'Clear Current Song',
                  subtitle: hasCurrent
                      ? 'Delete cache for "${media.title}"'
                      : 'No active song to clear',
                  icon: Icons.music_note_rounded,
                  iconColor: const Color(0xFFFFB74D),
                  enabled: hasCurrent,
                  onTap: hasCurrent
                      ? () => _confirmClear(context, 'current', currentKey!)
                      : null,
                ),
                SettingsRow(
                  title: 'Clear All Songs',
                  subtitle: 'Delete all saved lyrics and artwork',
                  icon: Icons.delete_sweep_rounded,
                  isDestructive: true,
                  onTap: () => _confirmClear(context, 'all', null),
                ),
              ],
            );
          },
        ),
      ],
    );
  }

  void _confirmClear(BuildContext context, String mode, String? key) {
    showDialog(
      context: context,
      builder: (context) => AlertDialog(
        backgroundColor: const Color(0xFF18181B),
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(20),
          side: BorderSide(color: Colors.white.withValues(alpha: 0.08)),
        ),
        title: Text(
          mode == 'all' ? 'Clear All Cache?' : 'Clear Song Cache?',
          style: const TextStyle(
            color: Colors.white,
            fontFamily: 'Display',
            fontFamilyFallback: kGlobalFontFallbacks,
            fontWeight: FontWeight.w700,
          ),
        ),
        content: Text(
          mode == 'all'
              ? 'This will delete all saved lyrics and artwork from your device.'
              : 'This will delete the saved lyrics and artwork for the current song.',
          style: TextStyle(
            color: Colors.white.withValues(alpha: 0.72),
            fontFamily: 'Display',
            fontFamilyFallback: kGlobalFontFallbacks,
          ),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context),
            child: Text(
              'Cancel',
              style: TextStyle(color: Colors.white.withValues(alpha: 0.5)),
            ),
          ),
          TextButton(
            onPressed: () async {
              Navigator.pop(context);
              if (mode == 'all') {
                await CacheService.clearAll();
              } else if (key != null) {
                await CacheService.clearSong(key);
              }
              if (context.mounted) {
                ScaffoldMessenger.of(context).showSnackBar(
                  const SnackBar(
                    content: Text('Cache cleared successfully'),
                    duration: Duration(seconds: 2),
                    behavior: SnackBarBehavior.floating,
                  ),
                );
              }
            },
            child: const Text(
              'Clear',
              style: TextStyle(
                color: Colors.redAccent,
                fontWeight: FontWeight.w700,
              ),
            ),
          ),
        ],
      ),
    );
  }

  Future<_CacheSummary> _loadCacheSummary() async {
    await CacheService.syncIndexWithFiles();
    final index = await CacheService.getIndex();
    final sizeBytes = await CacheService.cacheSizeBytes();
    return _CacheSummary(index.length, sizeBytes);
  }

  String _formatBytes(int bytes) {
    if (bytes < 1024) return '$bytes B';
    final kb = bytes / 1024;
    if (kb < 1024) return '${kb.toStringAsFixed(1)} KB';
    final mb = kb / 1024;
    return '${mb.toStringAsFixed(1)} MB';
  }
}

class _CacheSummary {
  final int count;
  final int sizeBytes;

  const _CacheSummary(this.count, this.sizeBytes);
}
