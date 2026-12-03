import 'package:flutter/material.dart';

import '../core/font_fallbacks.dart';
import '../services/settings_service.dart';
import '../widgets/settings_ui.dart';

class BackgroundSettingsScreen extends StatelessWidget {
  const BackgroundSettingsScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final settings = SettingsService();

    return SettingsScaffold(
      title: 'Background Style',
      children: [
        const SettingsSectionHeader('Select Style'),
        ValueListenableBuilder<BackgroundStyle>(
          valueListenable: settings.backgroundStyle,
          builder: (context, currentStyle, _) {
            return SettingsGroup(
              margin: const EdgeInsets.only(bottom: 8),
              children: [
                for (final style in BackgroundStyle.values)
                  _buildStyleOptionTile(
                    style: style,
                    selected: style == currentStyle,
                    onTap: () => settings.backgroundStyle.value = style,
                  ),
              ],
            );
          },
        ),
        ValueListenableBuilder<BackgroundStyle>(
          valueListenable: settings.backgroundStyle,
          builder: (context, currentStyle, _) {
            return AnimatedSize(
              duration: const Duration(milliseconds: 240),
              curve: Curves.easeOutCubic,
              alignment: Alignment.topCenter,
              clipBehavior: Clip.hardEdge,
              child: AnimatedSwitcher(
                duration: const Duration(milliseconds: 200),
                switchInCurve: Curves.easeOutCubic,
                switchOutCurve: Curves.easeInCubic,
                layoutBuilder: (currentChild, previousChildren) {
                  return Stack(
                    alignment: Alignment.topCenter,
                    children: [
                      for (final prev in previousChildren)
                        Positioned(top: 0, left: 0, right: 0, child: prev),
                      ?currentChild,
                    ],
                  );
                },
                child: KeyedSubtree(
                  key: ValueKey(currentStyle),
                  child: _buildStyleOptions(currentStyle, settings),
                ),
              ),
            );
          },
        ),
        const SizedBox(height: 6),
        const SettingsInfoNote(
          'Each style is optimized for performance and keeps lyrics readable by adapting brightness automatically to the current cover.',
        ),
      ],
    );
  }

  Widget _buildStyleOptions(BackgroundStyle style, SettingsService settings) {
    switch (style) {
      case BackgroundStyle.spinningBlur:
        return _buildOptionsGroup(
          title: 'Dynamic Blur Settings',
          rows: [
            ValueListenableBuilder<double>(
              valueListenable: settings.blurIntensity,
              builder: (context, val, _) => SettingsSliderRow(
                label: 'Blur Intensity',
                icon: Icons.blur_linear_rounded,
                iconColor: const Color(0xFFAB7DF8),
                value: val,
                min: 0.0,
                max: 80.0,
                formattedValue: val.toStringAsFixed(1),
                onChanged: (next) => settings.blurIntensity.value = next,
              ),
            ),
            ValueListenableBuilder<double>(
              valueListenable: settings.blurAnimationSpeed,
              builder: (context, val, _) => SettingsSliderRow(
                label: 'Animation Speed',
                icon: Icons.speed_rounded,
                iconColor: const Color(0xFF4CC9F0),
                value: val,
                min: 0.2,
                max: 3.0,
                formattedValue: '${val.toStringAsFixed(1)}x',
                onChanged: (next) => settings.blurAnimationSpeed.value = next,
              ),
            ),
          ],
          onReset: () {
            settings.blurIntensity.value = 4.5;
            settings.blurAnimationSpeed.value = 1.0;
          },
        );
      case BackgroundStyle.acrylic:
        return _buildOptionsGroup(
          title: 'Acrylic Texture Settings',
          rows: [
            ValueListenableBuilder<double>(
              valueListenable: settings.grainIntensity,
              builder: (context, val, _) => SettingsSliderRow(
                label: 'Grain Intensity',
                icon: Icons.grain_rounded,
                iconColor: const Color(0xFF4CC9F0),
                value: val,
                min: 0.0,
                max: 0.15,
                formattedValue: val.toStringAsFixed(2),
                onChanged: (next) => settings.grainIntensity.value = next,
              ),
            ),
          ],
          onReset: () {
            settings.grainIntensity.value = 0.04;
          },
        );
      case BackgroundStyle.staticColor:
        return _buildOptionsGroup(
          title: 'Static Color Settings',
          rows: [
            ValueListenableBuilder<double>(
              valueListenable: settings.staticVibrancy,
              builder: (context, val, _) => SettingsSliderRow(
                label: 'Vibrancy',
                icon: Icons.contrast_rounded,
                iconColor: const Color(0xFFFF5E7E),
                value: val,
                min: 0.0,
                max: 3.0,
                formattedValue: '${val.toStringAsFixed(1)}x',
                onChanged: (next) => settings.staticVibrancy.value = next,
              ),
            ),
            ValueListenableBuilder<double>(
              valueListenable: settings.staticContrast,
              builder: (context, val, _) => SettingsSliderRow(
                label: 'Contrast',
                icon: Icons.brightness_medium_rounded,
                iconColor: const Color(0xFFFFB74D),
                value: val,
                min: 0.2,
                max: 2.5,
                formattedValue: '${val.toStringAsFixed(1)}x',
                onChanged: (next) => settings.staticContrast.value = next,
              ),
            ),
          ],
          onReset: () {
            settings.staticVibrancy.value = 1.8;
            settings.staticContrast.value = 1.0;
          },
        );
    }
  }

  Widget _buildOptionsGroup({
    required String title,
    required List<Widget> rows,
    required VoidCallback onReset,
  }) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const SizedBox(height: 10),
        SettingsSectionHeader(title),
        SettingsGroup(
          children: [
            ...rows,
            Material(
              type: MaterialType.transparency,
              child: InkWell(
                onTap: onReset,
                child: Padding(
                  padding: const EdgeInsets.symmetric(vertical: 14),
                  child: Row(
                    mainAxisAlignment: MainAxisAlignment.center,
                    children: [
                      Icon(
                        Icons.refresh_rounded,
                        size: 17,
                        color: Colors.white.withValues(alpha: 0.7),
                      ),
                      const SizedBox(width: 8),
                      Text(
                        'Reset Defaults',
                        style: TextStyle(
                          color: Colors.white.withValues(alpha: 0.78),
                          fontSize: 13.5,
                          fontWeight: FontWeight.w600,
                          fontFamily: 'Display',
                          fontFamilyFallback: kGlobalFontFallbacks,
                        ),
                      ),
                    ],
                  ),
                ),
              ),
            ),
          ],
        ),
      ],
    );
  }

  Widget _buildStyleOptionTile({
    required BackgroundStyle style,
    required bool selected,
    required VoidCallback onTap,
  }) {
    return Material(
      type: MaterialType.transparency,
      child: InkWell(
        onTap: onTap,
        child: AnimatedContainer(
          duration: const Duration(milliseconds: 180),
          curve: Curves.easeOutCubic,
          color: selected
              ? kSettingsAccent.withValues(alpha: 0.10)
              : Colors.transparent,
          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 14),
          child: Row(
            children: [
              AnimatedContainer(
                duration: const Duration(milliseconds: 180),
                curve: Curves.easeOutCubic,
                width: 40,
                height: 40,
                decoration: BoxDecoration(
                  color: selected
                      ? kSettingsAccent.withValues(alpha: 0.18)
                      : Colors.white.withValues(alpha: 0.06),
                  borderRadius: BorderRadius.circular(12),
                  border: Border.all(
                    color: selected
                        ? kSettingsAccent.withValues(alpha: 0.45)
                        : Colors.transparent,
                  ),
                ),
                child: Icon(
                  _getIconForStyle(style),
                  color: selected ? kSettingsAccent : Colors.white70,
                  size: 20,
                ),
              ),
              const SizedBox(width: 14),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      _getStyleName(style),
                      style: TextStyle(
                        color: Colors.white,
                        fontSize: 15.5,
                        fontWeight: selected ? FontWeight.w700 : FontWeight.w500,
                        fontFamily: 'Display',
                        fontFamilyFallback: kGlobalFontFallbacks,
                      ),
                    ),
                    const SizedBox(height: 2),
                    Text(
                      _getStyleDescription(style),
                      style: TextStyle(
                        color: Colors.white.withValues(alpha: 0.48),
                        fontSize: 12.5,
                        fontFamily: 'Display',
                        fontFamilyFallback: kGlobalFontFallbacks,
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(width: 12),
              AnimatedScale(
                scale: selected ? 1.0 : 0.6,
                duration: const Duration(milliseconds: 180),
                curve: Curves.easeOutCubic,
                child: AnimatedOpacity(
                  opacity: selected ? 1.0 : 0.0,
                  duration: const Duration(milliseconds: 150),
                  child: const Icon(
                    Icons.check_circle_rounded,
                    color: kSettingsAccent,
                    size: 20,
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  String _getStyleName(BackgroundStyle style) {
    switch (style) {
      case BackgroundStyle.spinningBlur:
        return 'Dynamic Blur';
      case BackgroundStyle.acrylic:
        return 'Acrylic Texture';
      case BackgroundStyle.staticColor:
        return 'Static Color';
    }
  }

  String _getStyleDescription(BackgroundStyle style) {
    switch (style) {
      case BackgroundStyle.spinningBlur:
        return 'Flowing vibrant artwork colors';
      case BackgroundStyle.acrylic:
        return 'Frosted glass sheen & fine grain';
      case BackgroundStyle.staticColor:
        return 'Minimal color-matched gradient';
    }
  }

  IconData _getIconForStyle(BackgroundStyle style) {
    switch (style) {
      case BackgroundStyle.spinningBlur:
        return Icons.auto_awesome_rounded;
      case BackgroundStyle.acrylic:
        return Icons.blur_on_rounded;
      case BackgroundStyle.staticColor:
        return Icons.palette_rounded;
    }
  }
}
