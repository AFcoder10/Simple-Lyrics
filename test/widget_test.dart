import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:simple_lyrics/main.dart';
import 'package:simple_lyrics/services/settings_service.dart';

void main() {
  testWidgets('App launches without errors', (WidgetTester tester) async {
    SharedPreferences.setMockInitialValues({});
    await SettingsService().init();

    await tester.pumpWidget(const SimpleLyricsApp());
    expect(find.byType(SimpleLyricsApp), findsOneWidget);

    // Drain any post-frame update checks and initial hide timers cleanly.
    await tester.pump(const Duration(seconds: 4));
  });
}
