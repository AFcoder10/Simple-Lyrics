import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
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

enum _Section {
  appearance('Appearance', Icons.palette_rounded, Color(0xFFAB7DF8)),
  lyrics('Lyrics', Icons.library_music_rounded, Color(0xFFFF5E7E)),
  immersive('Immersive Effects', Icons.blur_on_rounded, Color(0xFF4CC9F0)),
  haptics('Haptics', Icons.vibration_rounded, Color(0xFFFFB74D)),
  storage('Storage & Cache', Icons.storage_rounded, Color(0xFF2EC4B6)),
  updates('Updates', Icons.system_update_rounded, kSettingsAccent);

  const _Section(this.label, this.icon, this.color);

  final String label;
  final IconData icon;
  final Color color;
}

/// Opens the desktop settings as a two-pane overlay: section navigation down
/// the left, section content on the right.
Future<void> showWindowsSettings(
    BuildContext context, MediaSessionService service) {
  return showGeneralDialog<void>(
    context: context,
    barrierDismissible: true,
    barrierLabel: MaterialLocalizations.of(context).modalBarrierDismissLabel,
    barrierColor: Colors.black.withValues(alpha: 0.65),
    transitionDuration: const Duration(milliseconds: 340),
    pageBuilder: (context, animation, secondaryAnimation) =>
        WindowsSettings(service: service),
    transitionBuilder: (context, animation, secondaryAnimation, child) {
      return buildSettingsTransition(
        animation: animation,
        secondaryAnimation: secondaryAnimation,
        child: child,
        includeSecondary: false,
        compact: true,
      );
    },
  );
}

class WindowsSettings extends StatefulWidget {
  final MediaSessionService service;

  const WindowsSettings({super.key, required this.service});

  @override
  State<WindowsSettings> createState() => _WindowsSettingsState();
}

class _WindowsSettingsState extends State<WindowsSettings> {
  _Section _section = _Section.appearance;
  bool _checkingUpdate = false;
  late final Future<PackageInfo> _packageInfoFuture = PackageInfo.fromPlatform();

  @override
  Widget build(BuildContext context) {
    return CallbackShortcuts(
      bindings: {
        const SingleActivator(LogicalKeyboardKey.escape): () =>
            Navigator.of(context).maybePop(),
      },
      child: Focus(
        autofocus: true,
        child: Dialog(
          backgroundColor: Colors.transparent,
          insetPadding: const EdgeInsets.symmetric(horizontal: 64, vertical: 48),
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 980, maxHeight: 680),
            child: Container(
              clipBehavior: Clip.antiAlias,
              decoration: BoxDecoration(
                color: const Color(0xFF151518),
                borderRadius: BorderRadius.circular(18),
                border:
                    Border.all(color: Colors.white.withValues(alpha: 0.09)),
                boxShadow: [
                  BoxShadow(
                    color: Colors.black.withValues(alpha: 0.55),
                    blurRadius: 40,
                    offset: const Offset(0, 20),
                  ),
                ],
              ),
              child: Row(
                children: [
                  _buildNav(),
                  Container(
                    width: 1,
                    color: Colors.white.withValues(alpha: 0.07),
                  ),
                  Expanded(child: _buildPane()),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }

  Widget _buildNav() {
    return Container(
      width: 268,
      color: const Color(0xFF101012),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          const Padding(
            padding: EdgeInsets.fromLTRB(22, 22, 22, 16),
            child: Text(
              'Settings',
              style: TextStyle(
                fontFamily: 'Display',
                fontFamilyFallback: kGlobalFontFallbacks,
                fontSize: 22,
                fontWeight: FontWeight.w700,
                letterSpacing: -0.3,
                color: Colors.white,
              ),
            ),
          ),
          for (final section in _Section.values)
            _NavTile(
              section: section,
              selected: section == _section,
              onTap: () => setState(() => _section = section),
            ),
          const Spacer(),
          Padding(
            padding: const EdgeInsets.all(20),
            child: _VersionLabel(future: _packageInfoFuture),
          ),
        ],
      ),
    );
  }

  Widget _buildPane() {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(26, 16, 16, 14),
          child: Row(
            children: [
              Expanded(
                child: AnimatedSwitcher(
                  duration: const Duration(milliseconds: 160),
                  switchInCurve: Curves.easeOutCubic,
                  switchOutCurve: Curves.easeInCubic,
                  layoutBuilder: (currentChild, previousChildren) {
                    return Stack(
                      alignment: Alignment.centerLeft,
                      children: [
                        ...previousChildren,
                        ?currentChild,
                      ],
                    );
                  },
                  child: Text(
                    _section.label,
                    key: ValueKey(_section),
                    style: const TextStyle(
                      fontFamily: 'Display',
                      fontFamilyFallback: kGlobalFontFallbacks,
                      fontSize: 20,
                      fontWeight: FontWeight.w700,
                      letterSpacing: -0.2,
                      color: Colors.white,
                    ),
                  ),
                ),
              ),
              IconButton(
                onPressed: () => Navigator.of(context).maybePop(),
                tooltip: 'Close (Esc)',
                icon: Container(
                  padding: const EdgeInsets.all(6),
                  decoration: BoxDecoration(
                    color: Colors.white.withValues(alpha: 0.08),
                    shape: BoxShape.circle,
                  ),
                  child: const Icon(
                    Icons.close_rounded,
                    color: Colors.white70,
                    size: 18,
                  ),
                ),
                hoverColor: Colors.transparent,
                splashRadius: 20,
                constraints: const BoxConstraints(minWidth: 38, minHeight: 38),
              ),
            ],
          ),
        ),
        Container(height: 1, color: Colors.white.withValues(alpha: 0.07)),
        Expanded(
          child: AnimatedSwitcher(
            duration: const Duration(milliseconds: 180),
            switchInCurve: Curves.easeOutCubic,
            switchOutCurve: Curves.easeInCubic,
            transitionBuilder: (child, animation) {
              return FadeTransition(
                opacity: animation,
                child: child,
              );
            },
            child: KeyedSubtree(
              key: ValueKey(_section),
              child: _buildSection(),
            ),
          ),
        ),
      ],
    );
  }

  Widget _buildSection() {
    switch (_section) {
      case _Section.appearance:
        return const AppearanceSettingsScreen(embedded: true);
      case _Section.lyrics:
        return const LyricsSettingsScreen(embedded: true);
      case _Section.immersive:
        return const ImmersiveEffectsSettingsScreen(embedded: true);
      case _Section.haptics:
        return const HapticSettingsScreen(embedded: true);
      case _Section.storage:
        return StorageCacheSettingsScreen(
            service: widget.service, embedded: true);
      case _Section.updates:
        return _UpdatesPane(
          checking: _checkingUpdate,
          onCheck: _checkForUpdate,
        );
    }
  }

  Future<void> _checkForUpdate() async {
    if (_checkingUpdate) return;
    setState(() => _checkingUpdate = true);
    try {
      await UpdateService.checkAndShowUpdate(context);
    } finally {
      if (mounted) setState(() => _checkingUpdate = false);
    }
  }
}

class _NavTile extends StatelessWidget {
  final _Section section;
  final bool selected;
  final VoidCallback onTap;

  const _NavTile({
    required this.section,
    required this.selected,
    required this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 2),
      child: AnimatedContainer(
        duration: const Duration(milliseconds: 150),
        curve: Curves.easeOutCubic,
        decoration: BoxDecoration(
          color: selected
              ? Colors.white.withValues(alpha: 0.10)
              : Colors.transparent,
          borderRadius: BorderRadius.circular(10),
        ),
        child: Material(
          type: MaterialType.transparency,
          child: InkWell(
            onTap: onTap,
            borderRadius: BorderRadius.circular(10),
            hoverColor: Colors.white.withValues(alpha: 0.05),
            child: SizedBox(
              height: 44,
              child: Row(
                children: [
                  const SizedBox(width: 10),
                  SettingsIconBadge(
                    icon: section.icon,
                    color: selected ? section.color : Colors.white,
                    size: 28,
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Text(
                      section.label,
                      style: TextStyle(
                        fontFamily: 'Display',
                        fontFamilyFallback: kGlobalFontFallbacks,
                        fontSize: 14,
                        fontWeight:
                            selected ? FontWeight.w600 : FontWeight.w400,
                        color: selected ? Colors.white : Colors.white70,
                      ),
                    ),
                  ),
                  const SizedBox(width: 12),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class _UpdatesPane extends StatelessWidget {
  final bool checking;
  final VoidCallback onCheck;

  const _UpdatesPane({required this.checking, required this.onCheck});

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.fromLTRB(26, 20, 26, 28),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const SettingsSectionHeader('Application'),
          SettingsGroup(
            children: [
              SettingsRow(
                title: 'Check for Updates',
                subtitle: 'Download the latest features and fixes from GitHub',
                icon: Icons.system_update_rounded,
                iconColor: kSettingsAccent,
                onTap: checking ? null : onCheck,
                trailing: checking
                    ? const SizedBox(
                        width: 20,
                        height: 20,
                        child: CircularProgressIndicator(
                          strokeWidth: 2,
                          valueColor: AlwaysStoppedAnimation<Color>(Colors.white70),
                        ),
                      )
                    : Container(
                        padding: const EdgeInsets.symmetric(
                            horizontal: 14, vertical: 7),
                        decoration: BoxDecoration(
                          color: kSettingsAccent.withValues(alpha: 0.18),
                          borderRadius: BorderRadius.circular(9),
                          border: Border.all(
                            color: kSettingsAccent.withValues(alpha: 0.40),
                          ),
                        ),
                        child: const Text(
                          'Check now',
                          style: TextStyle(
                            color: kSettingsAccent,
                            fontSize: 13,
                            fontWeight: FontWeight.w600,
                            fontFamily: 'Display',
                            fontFamilyFallback: kGlobalFontFallbacks,
                          ),
                        ),
                      ),
              ),
            ],
          ),
        ],
      ),
    );
  }
}

class _VersionLabel extends StatelessWidget {
  final Future<PackageInfo> future;

  const _VersionLabel({required this.future});

  @override
  Widget build(BuildContext context) {
    return FutureBuilder<PackageInfo>(
      future: future,
      builder: (context, snapshot) {
        final version = snapshot.hasData ? snapshot.data!.version : '…';
        return Text(
          'Simple Lyrics v$version',
          style: TextStyle(
            fontFamily: 'Display',
            fontFamilyFallback: kGlobalFontFallbacks,
            fontSize: 12,
            color: Colors.white.withValues(alpha: 0.30),
          ),
        );
      },
    );
  }
}
