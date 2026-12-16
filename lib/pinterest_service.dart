import 'dart:convert';

import 'package:dio/dio.dart';

class PinterestService {
  final Dio dio = Dio(BaseOptions(
    followRedirects: true,
    maxRedirects: 8,
    connectTimeout: const Duration(seconds: 20),
    receiveTimeout: const Duration(seconds: 40),
    headers: {
      'User-Agent':
          'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 '
              '(KHTML, like Gecko) Chrome/124.0 Safari/537.36',
      'Accept-Language': 'en-US,en;q=0.9',
    },
  ));

  /// Pulls the first Pinterest URL out of any shared text.
  String? extractLink(String text) {
    final m = RegExp(r'https?://[^\s]*(pinterest\.[a-z.]+|pin\.it)[^\s]*',
            caseSensitive: false)
        .firstMatch(text);
    return m?.group(0);
  }

  /// Returns a direct .mp4 URL for the pin, or throws.
  Future<String> resolveVideoUrl(String link) async {
    String html = '';
    String finalUrl = link;

    try {
      final res = await dio.get<String>(link,
          options: Options(responseType: ResponseType.plain));
      html = (res.data ?? '').replaceAll(r'\/', '/');
      finalUrl = res.realUri.toString();
    } catch (_) {
      // fall through; try API below if we can get an id
    }

    // 1) Direct mp4 in page data
    final fromHtml = _fromHtml(html);
    if (fromHtml != null) return fromHtml;

    // 2) Pinterest's own JSON endpoint
    final id = RegExp(r'/pin/(?:[^/]*--)?(\d+)').firstMatch(finalUrl)?.group(1);
    if (id != null) {
      final fromApi = await _fromApi(id);
      if (fromApi != null) return fromApi;
    }

    throw Exception('No video found. The pin may be an image or private.');
  }

  String? _fromHtml(String html) {
    if (html.isEmpty) return null;

    final mp4s = RegExp(r'https://v\d*\.pinimg\.com[^"\s<>\\]*?\.mp4')
        .allMatches(html)
        .map((m) => m.group(0)!)
        .toSet()
        .toList();
    if (mp4s.isNotEmpty) {
      mp4s.sort((a, b) => _score(b).compareTo(_score(a)));
      return mp4s.first;
    }

    final hls =
        RegExp(r'https://[^"\s<>\\]*?\.m3u8').firstMatch(html)?.group(0);
    if (hls != null) return _hlsToMp4(hls);
    return null;
  }

  Future<String?> _fromApi(String id) async {
    try {
      final data = jsonEncode({
        'options': {'id': id, 'field_set_key': 'unauth_react'},
        'context': {}
      });
      final res = await dio.get<String>(
        'https://www.pinterest.com/resource/PinResource/get/',
        queryParameters: {'source_url': '/pin/$id/', 'data': data},
        options: Options(
          responseType: ResponseType.plain,
          headers: {'X-Requested-With': 'XMLHttpRequest'},
        ),
      );
      final body = jsonDecode(res.data ?? '{}') as Map<String, dynamic>;
      final videos = body['resource_response']?['data']?['videos']
          ?['video_list'] as Map<String, dynamic>?;
      if (videos == null) return null;

      String? best;
      int bestScore = -1;
      String? hls;
      videos.forEach((key, v) {
        final url = (v is Map ? v['url'] : null) as String?;
        if (url == null) return;
        if (url.endsWith('.mp4')) {
          final s = _score(url) > 0 ? _score(url) : _score(key);
          if (s > bestScore) {
            bestScore = s;
            best = url;
          }
        } else if (url.endsWith('.m3u8')) {
          hls = url;
        }
      });
      return best ?? (hls != null ? _hlsToMp4(hls!) : null);
    } catch (_) {
      return null;
    }
  }

  String _hlsToMp4(String hls) =>
      hls.replaceFirst('/hls/', '/720p/').replaceFirst('.m3u8', '.mp4');

  int _score(String s) {
    for (final q in ['1080', '720', '480', '360']) {
      if (s.contains(q)) return int.parse(q);
    }
    return 0;
  }
}
