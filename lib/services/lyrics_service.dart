import 'dart:convert';
import 'dart:io';

import 'package:flutter/foundation.dart';

import 'cache_service.dart';
import 'lyrics_models.dart';
import 'ttml_parser.dart';

/// Service that fetches lyrics from the bareminimum-lyrics API.
///
/// Sends a POST request with song_name and artist_name,
/// receives TTML-formatted lyrics, and parses them into
/// structured [LyricsData].
class LyricsService {
  static const _apiUrl = 'https://bareminimum-lyrics.vercel.app/api/v1/lyrics';
  static const _requestTimeout = Duration(seconds: 12);
  static const _maxMemoryCacheEntries = 100;

  final HttpClient _client = HttpClient()
    ..connectionTimeout = const Duration(seconds: 8);
  final Map<String, String> _lyricsCache = {};

  /// Fetch and parse lyrics for the given song and artist.
  ///
  /// Forwards optional [albumName], [durationMs], and [isrc] hints per the
  /// bareminimum-lyrics `/api/v1/lyrics` contract so the backend's scorer and
  /// edition filter can disambiguate singles, remixes, and live releases.
  Future<LyricsData> fetchLyrics({
    required String songName,
    required String artistName,
    String? albumName,
    int? durationMs,
    String? isrc,
  }) async {
    final rawSong = songName.trim();
    final rawArtist = artistName.trim();
    if (rawSong.isEmpty || rawSong == 'No media playing') {
      return LyricsData.empty();
    }

    final cacheKey = CacheService.makeKey(rawSong, rawArtist);
    final cachedTtml = _lyricsCache[cacheKey] ??
        await CacheService.readLyrics(cacheKey);
    if (cachedTtml != null && cachedTtml.isNotEmpty) {
      _putInMemoryCache(cacheKey, cachedTtml);
      final cachedData = await _parseTtml(cachedTtml);
      if (!cachedData.isEmpty) {
        return cachedData;
      }
    }

    final cleanedSong = _cleanMetadata(rawSong);
    final cleanedArtist = _cleanMetadata(rawArtist);
    final strippedSong = _stripDecorations(cleanedSong);
    final primaryArt = _primaryArtist(_stripDecorations(cleanedArtist));
    final foldedSong = _asciiFold(strippedSong);
    final foldedArtist = _asciiFold(primaryArt);

    final queries = <_LyricsQuery>[];
    final seen = <String>{};

    // API requires both song_name and artist_name to have length >= 1.
    void addQuery(String s, String a) {
      final ts = s.trim();
      final ta = a.trim();
      if (ts.isEmpty || ta.isEmpty) return;
      final key = '${ts.toLowerCase()}|${ta.toLowerCase()}';
      if (seen.add(key)) queries.add(_LyricsQuery(ts, ta));
    }

    // Players like browsers sometimes leave artist empty and pack "Artist - Title".
    if (cleanedArtist.isEmpty) {
      final sep = cleanedSong.indexOf(' - ');
      if (sep > 0 && sep + 3 < cleanedSong.length) {
        final packedArtist = cleanedSong.substring(0, sep).trim();
        final packedSong = cleanedSong.substring(sep + 3).trim();
        addQuery(packedSong, packedArtist);
      }
    } else {
      // 0. Exact raw metadata (highest chance of exact hit + FB cache match).
      addQuery(rawSong, rawArtist);
      // 1. Cleaned / stripped + primary artist fallback if metadata had noise.
      addQuery(strippedSong, primaryArt);
      // 2. Stylized title overrides when relevant.
      for (final stylized in _stylizedTitleVariants(strippedSong)) {
        addQuery(stylized, primaryArt);
      }
      // 3. ASCII-folded fallback if accents/diacritics differ.
      addQuery(foldedSong, foldedArtist);
    }

    if (queries.isEmpty) return LyricsData.empty();

    final trimmedAlbum = albumName?.trim();
    final validAlbum =
        (trimmedAlbum != null && trimmedAlbum.isNotEmpty) ? trimmedAlbum : null;
    final validDurationMs =
        (durationMs != null && durationMs >= 1000 && durationMs <= 36000000)
            ? durationMs
            : null;
    final trimmedIsrc = isrc?.trim();
    final validIsrc =
        (trimmedIsrc != null && trimmedIsrc.isNotEmpty) ? trimmedIsrc : null;

    var attempt = 0;
    for (final query in queries) {
      _logAttempt(++attempt, query, 'focused');
      final result = await _fetchTtmlForQuery(
        query,
        albumName: validAlbum,
        durationMs: validDurationMs,
        isrc: validIsrc,
      );
      final ttml = result.ttml;
      final data = ttml == null ? LyricsData.empty() : await _parseTtml(ttml);
      if (!data.isEmpty) {
        _logHit(query);
        _putInMemoryCache(cacheKey, ttml!);
        await CacheService.writeLyrics(
          cacheKey,
          ttml,
          title: rawSong,
          artist: rawArtist,
        );
        return data;
      }
      if (result.abortRetries) {
        break;
      }
    }

    if (kDebugMode) {
      debugPrint(
        'LyricsService: no lyrics after $attempt attempts for "$rawSong" by "$rawArtist"',
      );
    }
    return LyricsData.empty();
  }

  void _putInMemoryCache(String key, String ttml) {
    if (_lyricsCache.length >= _maxMemoryCacheEntries &&
        !_lyricsCache.containsKey(key)) {
      _lyricsCache.remove(_lyricsCache.keys.first);
    }
    _lyricsCache[key] = ttml;
  }

  Future<({String? ttml, bool abortRetries})> _fetchTtmlForQuery(
    _LyricsQuery query, {
    String? albumName,
    int? durationMs,
    String? isrc,
  }) async {
    try {
      final payload = <String, dynamic>{
        'song_name': query.songName,
        'artist_name': query.artistName,
        'storefront': 'us',
        'include_fallback_sources': true,
        'album_name': ?albumName,
        'duration_ms': ?durationMs,
        'isrc': ?isrc,
      };
      final bodyBytes = utf8.encode(jsonEncode(payload));

      final request =
          await _client.postUrl(Uri.parse(_apiUrl)).timeout(_requestTimeout);
      request.headers.set('Content-Type', 'application/json');
      request.headers.set('Accept', 'application/json');
      request.headers.contentLength = bodyBytes.length;
      request.add(bodyBytes);

      final response = await request.close().timeout(_requestTimeout);
      final body = await response
          .transform(utf8.decoder)
          .join()
          .timeout(_requestTimeout);

      if (response.statusCode == 400 ||
          response.statusCode == 422 ||
          response.statusCode >= 500) {
        if (kDebugMode) {
          debugPrint('LyricsService HTTP ${response.statusCode}: $body');
        }
        return (ttml: null, abortRetries: true);
      }
      if (response.statusCode != 200) {
        return (ttml: null, abortRetries: false);
      }

      final json = jsonDecode(body) as Map<String, dynamic>;
      final lyricsJson = json['lyrics'] as Map<String, dynamic>?;
      if (lyricsJson == null) return (ttml: null, abortRetries: false);

      final data = lyricsJson['data'] as List<dynamic>?;
      if (data == null || data.isEmpty) return (ttml: null, abortRetries: false);

      final firstResult = data[0] as Map<String, dynamic>;
      final attributes = firstResult['attributes'] as Map<String, dynamic>?;
      final ttml = attributes?['ttmlLocalizations'] as String?;
      if (ttml == null || ttml.isEmpty) return (ttml: null, abortRetries: false);

      return (ttml: ttml, abortRetries: false);
    } catch (e) {
      if (kDebugMode) {
        debugPrint('LyricsService.fetchLyrics error: $e');
      }
      return (ttml: null, abortRetries: false);
    }
  }

  Future<LyricsData> _parseTtml(String ttml) {
    return compute(TtmlParser.parse, ttml);
  }

  void clearCache() {
    _lyricsCache.clear();
  }




  String _cleanMetadata(String value) {
    return value
        .replaceAll(RegExp(r'[’‘`´]'), "'")
        .replaceAll(RegExp(r'[“”]'), '"')
        .replaceAll('&', ' and ')
        .replaceAll(RegExp(r'[?¿!¡*]'), '') // Strip punctuation that breaks some APIs
        .replaceAll(RegExp(r'\s+'), ' ')
        .trim();
  }

  /// Release metadata that commonly trails a real title.
  static final RegExp _junkTail = RegExp(
    r'^(?:'
    r'remaster(?:ed|ing)?\b.*|'
    r'\d{4}\s*remaster(?:ed)?\b.*|'
    r'mono\b.*|stereo\b.*|'
    r'(?:single|album|radio|extended|club|original)\s+(?:version|edit)\b.*|'
    r'deluxe\b.*|anniversary\b.*|expanded\b.*|edition\b.*|re-?issue\b.*|'
    r'official\s+(?:music\s+)?video\b.*|lyric\s+video\b.*|'
    r'music\s+video\b.*|visuali[sz]er\b.*|'
    r'remix(?:ed)?\b.*'
    r')$',
    caseSensitive: false,
  );

  String _stripDecorations(String value) {
    var out = value
        .replaceAll(RegExp(r'\([^)]*\)|\[[^]]*\]'), '') // Strip (Official Video), [Remix], etc.
        .replaceAll(RegExp(r'\b(feat|ft|featuring)\.?\b.*', caseSensitive: false), '')
        .replaceAll(RegExp(r'\s+'), ' ')
        .trim();

    // Only drop what trails a " - " when it reads as release metadata. The
    // blanket strip this replaced destroyed real titles containing " - " and,
    // worse, turned a packed "Artist - Song" into just "Artist" — which then
    // matched an entirely different song.
    final sep = out.lastIndexOf(' - ');
    if (sep > 0 && _junkTail.hasMatch(out.substring(sep + 3))) {
      out = out.substring(0, sep).trim();
    }
    return out;
  }

  String _primaryArtist(String value) {
    return value
        .split(RegExp(r'\s*(,|&|\band\b|/|x)\s*', caseSensitive: false))
        .first
        .trim();
  }

  List<String> _stylizedTitleVariants(String value) {
    final normalized = _asciiFold(value).toLowerCase();
    final variants = <String>[];

    if (normalized == 'where are u now' || normalized == 'where are you now') {
      variants.add('Where Are Ü Now');
    }
    if (normalized == 'senorita') {
      variants.add('Señorita');
    }

    return variants;
  }

  String _asciiFold(String value) {
    const replacements = {
      'á': 'a', 'à': 'a', 'â': 'a', 'ä': 'a', 'ã': 'a', 'å': 'a', 'ā': 'a',
      'Á': 'A', 'À': 'A', 'Â': 'A', 'Ä': 'A', 'Ã': 'A', 'Å': 'A', 'Ā': 'A',
      'é': 'e', 'è': 'e', 'ê': 'e', 'ë': 'e', 'ē': 'e',
      'É': 'E', 'È': 'E', 'Ê': 'E', 'Ë': 'E', 'Ē': 'E',
      'í': 'i', 'ì': 'i', 'î': 'i', 'ï': 'i', 'ī': 'i',
      'Í': 'I', 'Ì': 'I', 'Î': 'I', 'Ï': 'I', 'Ī': 'I',
      'ó': 'o', 'ò': 'o', 'ô': 'o', 'ö': 'o', 'õ': 'o', 'ō': 'o',
      'Ó': 'O', 'Ò': 'O', 'Ô': 'O', 'Ö': 'O', 'Õ': 'O', 'Ō': 'O',
      'ú': 'u', 'ù': 'u', 'û': 'u', 'ü': 'u', 'ū': 'u',
      'Ú': 'U', 'Ù': 'U', 'Û': 'U', 'Ü': 'U', 'Ū': 'U',
      'ñ': 'n', 'Ñ': 'N', 'ç': 'c', 'Ç': 'C', 'ß': 'ss',
    };

    final buffer = StringBuffer();
    for (final rune in value.runes) {
      final char = String.fromCharCode(rune);
      buffer.write(replacements[char] ?? char);
    }
    return buffer.toString();
  }

  void _logAttempt(int attempt, _LyricsQuery query, String source) {
    if (!kDebugMode) return;
    debugPrint(
      'LyricsService: attempt $attempt [$source] "${query.songName}" / "${query.artistName}"',
    );
  }

  void _logHit(_LyricsQuery query) {
    if (!kDebugMode) return;
    debugPrint(
      'LyricsService: found lyrics for "${query.songName}" / "${query.artistName}"',
    );
  }

  void dispose() {
    _client.close();
  }
}

class _LyricsQuery {
  final String songName;
  final String artistName;

  const _LyricsQuery(this.songName, this.artistName);
}
