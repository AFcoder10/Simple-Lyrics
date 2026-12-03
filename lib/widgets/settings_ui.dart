import 'package:flutter/material.dart';
import '../core/font_fallbacks.dart';

const Color kSettingsAccent = Color(0xFF1DB954);
const Color kSettingsSurface = Color(0xFF0A0A0A);

/// Shared page shell for both full-screen mobile settings routes and embedded
/// desktop settings panes.
class SettingsScaffold extends StatelessWidget {
  final String title;
  final List<Widget> children;
  final bool embedded;
  final bool useCloseButton;

  const SettingsScaffold({
    super.key,
    required this.title,
    required this.children,
    this.embedded = false,
    this.useCloseButton = false,
  });

  @override
  Widget build(BuildContext context) {
    final contentPadding = embedded
        ? const EdgeInsets.fromLTRB(26, 20, 26, 28)
        : const EdgeInsets.fromLTRB(20, 8, 20, 36);

    if (embedded) {
      return Scaffold(
        backgroundColor: Colors.transparent,
        body: ListView(
          padding: contentPadding,
          children: children,
        ),
      );
    }

    return Scaffold(
      backgroundColor: kSettingsSurface,
      body: CustomScrollView(
        slivers: [
          SliverAppBar(
            backgroundColor: kSettingsSurface,
            surfaceTintColor: Colors.transparent,
            pinned: true,
            elevation: 0,
            automaticallyImplyLeading: false,
            leading: useCloseButton
                ? null
                : IconButton(
                    icon: const Icon(
                      Icons.arrow_back_ios_new_rounded,
                      color: Colors.white70,
                      size: 20,
                    ),
                    onPressed: () => Navigator.of(context).pop(),
                  ),
            title: Text(
              title,
              style: TextStyle(
                fontFamily: 'Display',
                fontFamilyFallback: kGlobalFontFallbacks,
                fontSize: useCloseButton ? 24 : 20,
                fontWeight: FontWeight.w700,
                letterSpacing: -0.3,
                color: Colors.white,
              ),
            ),
            actions: useCloseButton
                ? [
                    Padding(
                      padding: const EdgeInsets.only(right: 12),
                      child: IconButton(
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
                        onPressed: () => Navigator.of(context).pop(),
                      ),
                    ),
                  ]
                : null,
          ),
          SliverPadding(
            padding: contentPadding,
            sliver: SliverList(
              delegate: SliverChildListDelegate(children),
            ),
          ),
        ],
      ),
    );
  }
}

/// Uppercase section caption placed above [SettingsGroup] cards.
class SettingsSectionHeader extends StatelessWidget {
  final String title;
  final EdgeInsetsGeometry padding;

  const SettingsSectionHeader(
    this.title, {
    super.key,
    this.padding = const EdgeInsets.only(left: 6, bottom: 10, top: 8),
  });

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: padding,
      child: Text(
        title.toUpperCase(),
        style: TextStyle(
          color: Colors.white.withValues(alpha: 0.42),
          fontSize: 11.5,
          fontFamily: 'Display',
          fontFamilyFallback: kGlobalFontFallbacks,
          fontWeight: FontWeight.w700,
          letterSpacing: 1.15,
        ),
      ),
    );
  }
}

/// Frosted rounded container that groups related settings rows with clean
/// clipped ink splashes and hairline inset dividers.
class SettingsGroup extends StatelessWidget {
  final List<Widget> children;
  final EdgeInsetsGeometry margin;

  const SettingsGroup({
    super.key,
    required this.children,
    this.margin = const EdgeInsets.only(bottom: 18),
  });

  @override
  Widget build(BuildContext context) {
    return Container(
      margin: margin,
      decoration: BoxDecoration(
        color: Colors.white.withValues(alpha: 0.055),
        borderRadius: BorderRadius.circular(20),
        border: Border.all(color: Colors.white.withValues(alpha: 0.08)),
      ),
      child: ClipRRect(
        borderRadius: BorderRadius.circular(20),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            for (int i = 0; i < children.length; i++) ...[
              children[i],
              if (i < children.length - 1)
                Divider(
                  color: Colors.white.withValues(alpha: 0.07),
                  height: 1,
                  thickness: 1,
                  indent: 66,
                  endIndent: 16,
                ),
            ],
          ],
        ),
      ),
    );
  }
}

/// Color-tinted rounded-square icon badge used across mobile and desktop rows.
class SettingsIconBadge extends StatelessWidget {
  final IconData icon;
  final Color color;
  final double size;

  const SettingsIconBadge({
    super.key,
    required this.icon,
    this.color = Colors.white,
    this.size = 36,
  });

  @override
  Widget build(BuildContext context) {
    final isNeutral = color == Colors.white;
    return Container(
      width: size,
      height: size,
      decoration: BoxDecoration(
        color: isNeutral
            ? Colors.white.withValues(alpha: 0.08)
            : color.withValues(alpha: 0.16),
        borderRadius: BorderRadius.circular(size * 0.28),
        border: Border.all(
          color: isNeutral
              ? Colors.white.withValues(alpha: 0.08)
              : color.withValues(alpha: 0.30),
        ),
      ),
      child: Icon(
        icon,
        color: isNeutral ? Colors.white70 : color,
        size: size * 0.54,
      ),
    );
  }
}

/// Compact inline pill tag (e.g. `BETA`).
class SettingsBadge extends StatelessWidget {
  final String label;
  final Color color;

  const SettingsBadge({
    super.key,
    this.label = 'BETA',
    this.color = kSettingsAccent,
  });

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
      decoration: BoxDecoration(
        color: color.withValues(alpha: 0.18),
        borderRadius: BorderRadius.circular(5),
        border: Border.all(
          color: color.withValues(alpha: 0.40),
          width: 0.6,
        ),
      ),
      child: Text(
        label,
        style: TextStyle(
          color: color,
          fontSize: 9,
          fontWeight: FontWeight.w800,
          fontFamily: 'Display',
          fontFamilyFallback: kGlobalFontFallbacks,
          letterSpacing: 0.6,
        ),
      ),
    );
  }
}

/// Standard interactive row inside a [SettingsGroup].
class SettingsRow extends StatelessWidget {
  final String title;
  final String? subtitle;
  final IconData icon;
  final Color iconColor;
  final Widget? trailing;
  final VoidCallback? onTap;
  final bool enabled;
  final bool showBeta;
  final bool isDestructive;

  const SettingsRow({
    super.key,
    required this.title,
    this.subtitle,
    required this.icon,
    this.iconColor = Colors.white,
    this.trailing,
    this.onTap,
    this.enabled = true,
    this.showBeta = false,
    this.isDestructive = false,
  });

  @override
  Widget build(BuildContext context) {
    final effectiveColor = isDestructive ? Colors.redAccent : iconColor;
    final titleColor = !enabled
        ? Colors.white24
        : (isDestructive ? Colors.redAccent : Colors.white);
    final subtitleColor = !enabled
        ? Colors.white12
        : Colors.white.withValues(alpha: 0.50);

    return Material(
      type: MaterialType.transparency,
      child: InkWell(
        onTap: enabled ? onTap : null,
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 13),
          child: Row(
            children: [
              Opacity(
                opacity: enabled ? 1.0 : 0.45,
                child: SettingsIconBadge(icon: icon, color: effectiveColor),
              ),
              const SizedBox(width: 14),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Row(
                      children: [
                        Flexible(
                          child: Text(
                            title,
                            style: TextStyle(
                              color: titleColor,
                              fontSize: 15.5,
                              fontFamily: 'Display',
                              fontFamilyFallback: kGlobalFontFallbacks,
                              fontWeight: FontWeight.w600,
                              letterSpacing: -0.1,
                            ),
                          ),
                        ),
                        if (showBeta) ...[
                          const SizedBox(width: 8),
                          const SettingsBadge(),
                        ],
                      ],
                    ),
                    if (subtitle != null) ...[
                      const SizedBox(height: 2),
                      Text(
                        subtitle!,
                        style: TextStyle(
                          color: subtitleColor,
                          fontSize: 13,
                          fontFamily: 'Display',
                          fontFamilyFallback: kGlobalFontFallbacks,
                          fontWeight: FontWeight.w400,
                        ),
                      ),
                    ],
                  ],
                ),
              ),
              if (trailing != null) ...[
                const SizedBox(width: 10),
                trailing!,
              ],
            ],
          ),
        ),
      ),
    );
  }
}

/// Toggle row where tapping anywhere on the row flips the switch.
class SettingsToggleRow extends StatelessWidget {
  final String title;
  final String? subtitle;
  final IconData icon;
  final Color iconColor;
  final bool value;
  final ValueChanged<bool> onChanged;
  final bool showBeta;

  const SettingsToggleRow({
    super.key,
    required this.title,
    this.subtitle,
    required this.icon,
    this.iconColor = Colors.white,
    required this.value,
    required this.onChanged,
    this.showBeta = false,
  });

  @override
  Widget build(BuildContext context) {
    return SettingsRow(
      title: title,
      subtitle: subtitle,
      icon: icon,
      iconColor: iconColor,
      showBeta: showBeta,
      onTap: () => onChanged(!value),
      trailing: Switch.adaptive(
        value: value,
        activeThumbColor: kSettingsAccent,
        onChanged: onChanged,
      ),
    );
  }
}

/// Slider row inside a [SettingsGroup] with a tabular value badge beside the track.
class SettingsSliderRow extends StatelessWidget {
  final String label;
  final IconData icon;
  final Color iconColor;
  final double value;
  final double min;
  final double max;
  final int? divisions;
  final String formattedValue;
  final ValueChanged<double> onChanged;
  final double badgeWidth;

  const SettingsSliderRow({
    super.key,
    required this.label,
    required this.icon,
    this.iconColor = Colors.white,
    required this.value,
    required this.min,
    required this.max,
    this.divisions,
    required this.formattedValue,
    required this.onChanged,
    this.badgeWidth = 56,
  });

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.fromLTRB(16, 13, 16, 10),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              SettingsIconBadge(icon: icon, color: iconColor, size: 32),
              const SizedBox(width: 12),
              Expanded(
                child: Text(
                  label,
                  style: const TextStyle(
                    color: Colors.white,
                    fontSize: 15,
                    fontWeight: FontWeight.w600,
                    fontFamily: 'Display',
                    fontFamilyFallback: kGlobalFontFallbacks,
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 4),
          Row(
            children: [
              Expanded(
                child: SliderTheme(
                  data: SliderThemeData(
                    activeTrackColor: kSettingsAccent,
                    inactiveTrackColor: Colors.white.withValues(alpha: 0.12),
                    thumbColor: Colors.white,
                    overlayColor: kSettingsAccent.withValues(alpha: 0.14),
                    trackHeight: 3.5,
                    thumbShape: const RoundSliderThumbShape(enabledThumbRadius: 7),
                    overlayShape: const RoundSliderOverlayShape(overlayRadius: 16),
                  ),
                  child: Slider(
                    value: value.clamp(min, max),
                    min: min,
                    max: max,
                    divisions: divisions,
                    onChanged: onChanged,
                  ),
                ),
              ),
              const SizedBox(width: 10),
              Container(
                width: badgeWidth,
                padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 5),
                alignment: Alignment.center,
                decoration: BoxDecoration(
                  color: Colors.white.withValues(alpha: 0.08),
                  borderRadius: BorderRadius.circular(8),
                  border: Border.all(
                    color: Colors.white.withValues(alpha: 0.06),
                  ),
                ),
                child: Text(
                  formattedValue,
                  style: const TextStyle(
                    color: Colors.white,
                    fontSize: 12,
                    fontWeight: FontWeight.w600,
                    fontFeatures: [FontFeature.tabularFigures()],
                    fontFamily: 'Inter',
                    fontFamilyFallback: kGlobalFontFallbacks,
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

/// Subtle footnote card used below groups to explain a section cleanly.
class SettingsInfoNote extends StatelessWidget {
  final String text;

  const SettingsInfoNote(this.text, {super.key});

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
      decoration: BoxDecoration(
        color: Colors.white.withValues(alpha: 0.03),
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: Colors.white.withValues(alpha: 0.05)),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Icon(
            Icons.info_outline_rounded,
            color: Colors.white.withValues(alpha: 0.36),
            size: 18,
          ),
          const SizedBox(width: 10),
          Expanded(
            child: Text(
              text,
              style: TextStyle(
                color: Colors.white.withValues(alpha: 0.45),
                fontSize: 12.5,
                fontFamily: 'Display',
                fontFamilyFallback: kGlobalFontFallbacks,
                fontWeight: FontWeight.w400,
                height: 1.4,
              ),
            ),
          ),
        ],
      ),
    );
  }
}
