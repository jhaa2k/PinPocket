import 'dart:async';
import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:gal/gal.dart';
import 'package:path_provider/path_provider.dart';
import 'package:receive_sharing_intent/receive_sharing_intent.dart';

import 'pinterest_service.dart';

void main() => runApp(const PinSaveApp());

class PinSaveApp extends StatelessWidget {
  const PinSaveApp({super.key});
  @override
  Widget build(BuildContext context) => MaterialApp(
        title: 'PinPocket',
        debugShowCheckedModeBanner: false,
        theme: ThemeData(
          colorSchemeSeed: const Color(0xFFE60023),
          useMaterial3: true,
        ),
        home: const HomePage(),
      );
}

class HomePage extends StatefulWidget {
  const HomePage({super.key});
  @override
  State<HomePage> createState() => _HomePageState();
}

class _HomePageState extends State<HomePage> {
  final _ctrl = TextEditingController();
  final _svc = PinterestService();
  StreamSubscription? _sub;
  double? _progress;
  String _status = 'Paste a Pinterest link or share a pin to this app.';
  bool _busy = false;

  @override
  void initState() {
    super.initState();
    _sub = ReceiveSharingIntent.instance.getMediaStream().listen(_onShared);
    ReceiveSharingIntent.instance.getInitialMedia().then((v) {
      _onShared(v);
      ReceiveSharingIntent.instance.reset();
    });
  }

  void _onShared(List<SharedMediaFile> files) {
    if (!mounted || _busy || files.isEmpty) return;
    final link = _svc.extractLink(files.first.path);
    if (link != null) {
      _ctrl.text = link;
      _download();
    }
  }

  Future<void> _paste() async {
    final data = await Clipboard.getData('text/plain');
    if (!mounted) return;
    final link = _svc.extractLink(data?.text ?? '');
    if (link != null) {
      _ctrl.text = link;
    } else {
      setState(() => _status = 'No Pinterest link in clipboard.');
    }
  }

  Future<void> _download() async {
    if (!mounted || _busy) return;
    final link = _svc.extractLink(_ctrl.text);
    if (link == null) {
      setState(() => _status = 'Enter a valid Pinterest link.');
      return;
    }
    setState(() {
      _busy = true;
      _progress = null;
      _status = 'Finding video…';
    });
    File? temp;
    try {
      final videoUrl = await _svc.resolveVideoUrl(link);
      final dir = await getTemporaryDirectory();
      final path =
          '${dir.path}/pin_${DateTime.now().millisecondsSinceEpoch}.mp4';

      temp = File(path);
      if (!mounted) return;
      setState(() => _status = 'Downloading…');
      await _svc.dio.download(videoUrl, path, onReceiveProgress: (r, t) {
        if (mounted && t > 0) setState(() => _progress = r / t);
      });

      final allowed = await Gal.hasAccess(toAlbum: true) ||
          await Gal.requestAccess(toAlbum: true);
      if (!allowed) throw Exception('Allow gallery access to save videos.');
      await Gal.putVideo(path, album: 'PinPocket');
      if (mounted) setState(() => _status = 'Saved to your gallery ✓');
    } catch (e) {
      if (mounted) {
        setState(() => _status = 'Error: ${e.toString().split('\n').first}');
      }
    } finally {
      final file = temp;
      if (file != null) {
        try {
          await file.delete();
        } on FileSystemException {
          // The transfer may not have created a temporary file.
        }
      }
      if (mounted) {
        setState(() {
          _busy = false;
          _progress = null;
        });
      }
    }
  }

  @override
  void dispose() {
    _sub?.cancel();
    _ctrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final cs = Theme.of(context).colorScheme;
    return Scaffold(
      appBar: AppBar(title: const Text('PinPocket')),
      body: Padding(
        padding: const EdgeInsets.all(20),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            TextField(
              controller: _ctrl,
              decoration: InputDecoration(
                hintText: 'https://pin.it/…',
                border: const OutlineInputBorder(),
                suffixIcon: IconButton(
                    icon: const Icon(Icons.paste), onPressed: _paste),
              ),
            ),
            const SizedBox(height: 16),
            FilledButton.icon(
              onPressed: _busy ? null : _download,
              icon: const Icon(Icons.download),
              label: const Text('Download video'),
            ),
            const SizedBox(height: 24),
            if (_busy) LinearProgressIndicator(value: _progress),
            const SizedBox(height: 12),
            Text(_status, style: TextStyle(color: cs.onSurfaceVariant)),
            const Spacer(),
            Text(
              'Only download content you have the right to save. '
              'Respect creators’ copyright.',
              textAlign: TextAlign.center,
              style: Theme.of(context).textTheme.bodySmall,
            ),
          ],
        ),
      ),
    );
  }
}
