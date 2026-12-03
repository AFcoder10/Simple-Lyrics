import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'cache_service.dart';
import 'settings_service.dart';

/// Service that fetches static and animated covers using decoupled API endpoints.
class ArtworkService {
  static const String _baseUrl = 'https://bareminimum-lyrics.vercel.app';
  static const int _artworkSize = 600;
  static const Duration _requestTimeout = Duration(seconds: 12);
  static const int _maxMemoryCacheEntries = 60;

  final HttpClient _client = HttpClient()
    ..connectionTimeout = const Duration(seconds: 8);
  final Map<String, ArtworkResult?> _cache = {};

  static String? _nonEmptyString(dynamic value) {
    if (value is! String) return null;
    final trimmed = value.trim();
    return trimmed.isEmpty ? null : trimmed;
  }

  static int? _validDurationMs(int? durationMs) {
    if (durationMs == null || durationMs < 1000 || durationMs > 36000000) {
      return null;
    }
    return durationMs;
  }

  void _putInCache(String key, ArtworkResult? value) {
    if (_cache.length >= _maxMemoryCacheEntries && !_cache.containsKey(key)) {
      _cache.remove(_cache.keys.first);
    }
    _cache[key] = value;
  }

  /// Fetches artwork and resolves motion playlists.
  ///
  /// If static artwork is cached but animated URLs are not, displays static image
  /// instantly and triggers a background fetch to resolve the motion URLs.
  Future<ArtworkResult?> fetchArtwork({
    required String songName,
    required String artistName,
    String? albumName,
    int? durationMs,
    String? isrc,
    void Function(String tallUrl, String squareUrl)? onAnimatedArtworkResolved,
  }) async {
    var effectiveSong = songName.trim();
    var effectiveArtist = artistName.trim();
    if (effectiveSong.isEmpty || effectiveSong == 'No media playing') {
      return null;
    }

    // Handle packed "Artist - Title" when player omits artist field.
    if (effectiveArtist.isEmpty) {
      final sep = effectiveSong.indexOf(' - ');
      if (sep > 0 && sep + 3 < effectiveSong.length) {
        effectiveArtist = effectiveSong.substring(0, sep).trim();
        effectiveSong = effectiveSong.substring(sep + 3).trim();
      }
    }
    // API requires song_name and artist_name both have min_length >= 1.
    if (effectiveSong.isEmpty || effectiveArtist.isEmpty) return null;

    final cacheKey =
        '${_normalize(effectiveSong)}|${_normalize(effectiveArtist)}';
    if (_cache.containsKey(cacheKey)) return _cache[cacheKey];

    final diskKey = CacheService.makeKey(effectiveSong, effectiveArtist);
    final cachedDisk = await CacheService.readArtwork(diskKey);

    final validDurationMs = _validDurationMs(durationMs);
    final hintAlbum = _nonEmptyString(albumName) ?? cachedDisk?.matchedAlbum;
    final hintIsrc = _nonEmptyString(isrc) ?? cachedDisk?.isrc;
    final hintDurationMs = validDurationMs ?? cachedDisk?.durationMs;

    // 1. Static bytes are already cached: return static cover instantly!
    if (cachedDisk != null &&
        (cachedDisk.largeBytes != null || cachedDisk.smallBytes != null)) {
      final cachedResult = ArtworkResult(
        largeBytes: cachedDisk.largeBytes,
        smallBytes: cachedDisk.smallBytes,
        tallMasterUrl: cachedDisk.tallMasterUrl,
        squareMasterUrl: cachedDisk.squareMasterUrl,
      );
      _putInCache(cacheKey, cachedResult);

      // Check if animated artwork is enabled and HLS stream URLs are not yet cached
      final animatedEnabled = SettingsService().animatedArtworkEnabled.value;
      final needsAnimatedResolution = cachedDisk.tallMasterUrl == null ||
          cachedDisk.tallMasterUrl!.isEmpty ||
          cachedDisk.squareMasterUrl == null ||
          cachedDisk.squareMasterUrl!.isEmpty;

      if (animatedEnabled && needsAnimatedResolution) {
        _resolveAnimatedArtworkInBackground(
          songName: effectiveSong,
          artistName: effectiveArtist,
          albumName: hintAlbum,
          durationMs: hintDurationMs,
          isrc: hintIsrc,
          diskKey: diskKey,
          onResolved: onAnimatedArtworkResolved,
        );
      }

      return cachedResult;
    }

    // 2. Static bytes are NOT cached: fetch from /api/v1/artwork
    String? staticArtworkUrl = cachedDisk?.staticArtworkUrl;
    String? preferredDownloadUrl;
    String? matchedAlbum = hintAlbum;
    String? matchedIsrc = hintIsrc;
    int? resolvedDurationMs = hintDurationMs;
    final String? tallMasterUrl = cachedDisk?.tallMasterUrl;
    final String? squareMasterUrl = cachedDisk?.squareMasterUrl;

    if (staticArtworkUrl == null || staticArtworkUrl.isEmpty) {
      final staticJson = await _fetchStaticArtworkPayload(
        effectiveSong,
        effectiveArtist,
        hintAlbum,
        durationMs: hintDurationMs,
        isrc: hintIsrc,
      );
      if (staticJson != null) {
        staticArtworkUrl =
            _nonEmptyString(staticJson['static_artwork_url']) ??
                _nonEmptyString(staticJson['artwork_url']);
        final sizes =
            staticJson['static_artworks']?['sizes'] as Map<String, dynamic>?;
        preferredDownloadUrl =
            _nonEmptyString(staticJson['custom_size_url']) ??
                _nonEmptyString(sizes?['600x600']);
        matchedAlbum ??= _nonEmptyString(staticJson['matched_album']);
        matchedIsrc ??= _nonEmptyString(staticJson['isrc']);
        final apiDuration = staticJson['duration_ms'];
        if (apiDuration is int) {
          resolvedDurationMs ??= _validDurationMs(apiDuration);
        }
      }

      if (staticArtworkUrl == null && preferredDownloadUrl == null) {
        return null;
      }
    }

    try {
      // Download the 600x600 cover once and reuse its bytes for both slots.
      Uint8List? artworkBytes;
      if (preferredDownloadUrl != null) {
        artworkBytes = await _get(Uri.parse(preferredDownloadUrl));
      }
      if (artworkBytes == null && staticArtworkUrl != null) {
        artworkBytes =
            await _getArtworkAtSize(staticArtworkUrl, _artworkSize);
      }

      if (artworkBytes == null) return null;

      final result = ArtworkResult(
        largeBytes: artworkBytes,
        smallBytes: artworkBytes,
        tallMasterUrl: tallMasterUrl,
        squareMasterUrl: squareMasterUrl,
      );
      _putInCache(cacheKey, result);
      await CacheService.writeArtwork(
        diskKey,
        largeBytes: artworkBytes,
        tallMasterUrl: tallMasterUrl,
        squareMasterUrl: squareMasterUrl,
        staticArtworkUrl: staticArtworkUrl ?? preferredDownloadUrl,
        matchedAlbum: matchedAlbum,
        isrc: matchedIsrc,
        durationMs: resolvedDurationMs,
        title: effectiveSong,
        artist: effectiveArtist,
      );

      // Trigger animated artwork background fetch if not already resolved and animated is enabled
      final animatedEnabled = SettingsService().animatedArtworkEnabled.value;
      final needsAnimatedResolution = result.tallMasterUrl == null ||
          result.tallMasterUrl!.isEmpty ||
          result.squareMasterUrl == null ||
          result.squareMasterUrl!.isEmpty;
      if (animatedEnabled && needsAnimatedResolution) {
        _resolveAnimatedArtworkInBackground(
          songName: effectiveSong,
          artistName: effectiveArtist,
          albumName: matchedAlbum,
          durationMs: resolvedDurationMs,
          isrc: matchedIsrc,
          diskKey: diskKey,
          onResolved: onAnimatedArtworkResolved,
        );
      }

      return result;
    } catch (_) {
      return null;
    }
  }

  /// Internal helper to POST to the static /api/v1/artwork endpoint
  Future<Map<String, dynamic>?> _fetchStaticArtworkPayload(
    String songName,
    String artistName,
    String? albumName, {
    int? durationMs,
    String? isrc,
  }) async {
    try {
      final validDur = _validDurationMs(durationMs);
      final bodyBytes = utf8.encode(jsonEncode({
        'song_name': songName,
        'artist_name': artistName,
        // Album is a strong disambiguator when the title and artist are not
        // unique on their own. Omitted rather than faked when unknown.
        if (albumName != null && albumName.isNotEmpty) 'album_name': albumName,
        'duration_ms': ?validDur,
        if (isrc != null && isrc.isNotEmpty) 'isrc': isrc,
        'storefront': 'us',
        'width': _artworkSize,
        'height': _artworkSize,
      }));

      final request = await _client
          .postUrl(Uri.parse('$_baseUrl/api/v1/artwork'))
          .timeout(_requestTimeout);
      request.headers.set('Content-Type', 'application/json');
      request.headers.set('Accept', 'application/json');
      request.headers.contentLength = bodyBytes.length;
      request.add(bodyBytes);

      final response = await request.close().timeout(_requestTimeout);
      if (response.statusCode != 200) return null;

      final body = await response
          .transform(utf8.decoder)
          .join()
          .timeout(_requestTimeout);
      return jsonDecode(body) as Map<String, dynamic>;
    } catch (_) {
      return null;
    }
  }

  /// Internal helper to POST to the animated /api/v1/animated-artwork endpoint.
  /// Requires [albumName] (`min_length=1` in backend schema).
  Future<Map<String, dynamic>?> _fetchAnimatedArtworkPayload(
    String songName,
    String artistName,
    String albumName, {
    int? durationMs,
    String? isrc,
  }) async {
    if (albumName.trim().isEmpty) return null;

    try {
      final validDur = _validDurationMs(durationMs);
      final bodyBytes = utf8.encode(jsonEncode({
        'song_name': songName,
        'artist_name': artistName,
        'album_name': albumName.trim(),
        'duration_ms': ?validDur,
        if (isrc != null && isrc.isNotEmpty) 'isrc': isrc,
        'storefront': 'us',
        'artwork_type': 'tall',
        'quality': 720,
        'width': 720,
        'height': 960,
      }));

      final request = await _client
          .postUrl(Uri.parse('$_baseUrl/api/v1/animated-artwork'))
          .timeout(_requestTimeout);
      request.headers.set('Content-Type', 'application/json');
      request.headers.set('Accept', 'application/json');
      request.headers.contentLength = bodyBytes.length;
      request.add(bodyBytes);

      final response = await request.close().timeout(_requestTimeout);
      if (response.statusCode != 200) return null;

      final body = await response
          .transform(utf8.decoder)
          .join()
          .timeout(_requestTimeout);
      return jsonDecode(body) as Map<String, dynamic>;
    } catch (_) {
      return null;
    }
  }

  /// Resolves animated artwork HLS playlists in the background and saves links to disk cache.
  Future<void> _resolveAnimatedArtworkInBackground({
    required String songName,
    required String artistName,
    String? albumName,
    int? durationMs,
    String? isrc,
    required String diskKey,
    void Function(String tallUrl, String squareUrl)? onResolved,
  }) async {
    try {
      var resolvedAlbum = _nonEmptyString(albumName);
      var resolvedIsrc = _nonEmptyString(isrc);
      var resolvedDuration = _validDurationMs(durationMs);

      // /api/v1/animated-artwork requires album_name; if player omitted it,
      // ask /api/v1/artwork for matched_album first instead of sending a 422.
      if (resolvedAlbum == null) {
        final staticJson = await _fetchStaticArtworkPayload(
          songName,
          artistName,
          null,
          durationMs: resolvedDuration,
          isrc: resolvedIsrc,
        );
        if (staticJson != null) {
          resolvedAlbum = _nonEmptyString(staticJson['matched_album']);
          resolvedIsrc ??= _nonEmptyString(staticJson['isrc']);
          final apiDuration = staticJson['duration_ms'];
          if (apiDuration is int) {
            resolvedDuration ??= _validDurationMs(apiDuration);
          }
        }
      }

      if (resolvedAlbum == null) return;

      final animatedJson = await _fetchAnimatedArtworkPayload(
        songName,
        artistName,
        resolvedAlbum,
        durationMs: resolvedDuration,
        isrc: resolvedIsrc,
      );
      if (animatedJson == null) return;

      final animArtworks =
          animatedJson['animated_artworks'] as Map<String, dynamic>?;

      // Prefer custom_size_url (distance-matched tall stream), then tall_url / masters.
      final tallUrl = _nonEmptyString(animatedJson['custom_size_url']) ??
          _nonEmptyString(animatedJson['tall_url']) ??
          _nonEmptyString(animatedJson['tall_master_url']) ??
          _nonEmptyString(animArtworks?['tall']?['master_url']) ??
          '';

      final squareUrl = _nonEmptyString(animatedJson['square_url']) ??
          _nonEmptyString(animatedJson['square_master_url']) ??
          _nonEmptyString(animArtworks?['square']?['master_url']) ??
          '';

      if (tallUrl.isNotEmpty || squareUrl.isNotEmpty) {
        await CacheService.writeArtworkLinks(
          diskKey,
          tallMasterUrl: tallUrl,
          squareMasterUrl: squareUrl,
        );

        // Also dynamically update the in-memory cache to preserve these URLs for instant access
        final cacheKey = '${_normalize(songName)}|${_normalize(artistName)}';
        final current = _cache[cacheKey];
        if (current != null) {
          _putInCache(
            cacheKey,
            ArtworkResult(
              largeBytes: current.largeBytes,
              smallBytes: current.smallBytes,
              tallMasterUrl: tallUrl,
              squareMasterUrl: squareUrl,
            ),
          );
        }

        if (onResolved != null) {
          onResolved(tallUrl, squareUrl);
        }
      }
    } catch (_) {
      // Fail silently in background
    }
  }

  Future<Uint8List?> _getArtworkAtSize(String artworkUrl, int size) {
    var sizedUrl = artworkUrl
        .replaceAll('{w}', '$size')
        .replaceAll('{h}', '$size');
    sizedUrl = sizedUrl.replaceFirst(
      RegExp(r'\d+x\d+bb\.jpg$'),
      '${size}x${size}bb.jpg',
    );
    return _get(Uri.parse(sizedUrl));
  }

  String _normalize(String value) {
    return _asciiFold(value)
        .toLowerCase()
        .replaceAll(RegExp(r'\([^)]*\)|\[[^]]*\]'), '')
        .replaceAll(RegExp(r'[^a-z0-9]+'), ' ')
        .trim();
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

  Future<Uint8List?> _get(Uri uri) async {
    final request = await _client.getUrl(uri).timeout(_requestTimeout);
    final response = await request.close().timeout(_requestTimeout);
    if (response.statusCode != 200) return null;

    final chunks = <int>[];
    await for (final chunk in response.timeout(_requestTimeout)) {
      chunks.addAll(chunk);
    }
    return Uint8List.fromList(chunks);
  }

  void dispose() {
    _client.close(force: true);
  }

  void clearCache() {
    _cache.clear();
  }
}

class ArtworkResult {
  final Uint8List? largeBytes;
  final Uint8List? smallBytes;
  final String? tallMasterUrl;
  final String? squareMasterUrl;

  const ArtworkResult({
    required this.largeBytes,
    required this.smallBytes,
    this.tallMasterUrl,
    this.squareMasterUrl,
  });
}
