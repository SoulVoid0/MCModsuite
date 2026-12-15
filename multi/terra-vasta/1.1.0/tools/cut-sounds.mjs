// Cuts recorded sounds into Minecraft ambience assets with ffmpeg (needs ffmpeg + ffprobe on PATH).
//
//   node cut-sounds.mjs loop <in> <out.ogg> [seconds=40] [fade=3]
//     The steadiest stretch of the recording (no sudden events), with its tail crossfaded into its head so it
//     loops without a seam. Stereo kept (beds are not placed in space), levelled quietly (-26 LUFS).
//
//   node cut-sounds.mjs shots <in> <outPrefix> [count=3] [seconds=3] [minGap=2]
//     The clearest separate events (a drip, a hoot, a crack): onsets that stand well above the recording's own
//     floor, kept apart, each cut from just before its onset, faded out, mono (so the game can place it), peak -6 dB.
//
// Every output is Ogg Vorbis 44.1 kHz. Prints what it chose, with times, so a pick can be traced and redone.
import { execFileSync, spawnSync } from 'node:child_process';
import fs from 'node:fs';

const [mode, src, out, a1, a2, a3] = process.argv.slice(2);
const RATE = 8000, HOP = 0.05; // analysis: 8 kHz mono, 50 ms blocks

function envelope(file) {
  const raw = execFileSync('ffmpeg', ['-v', 'error', '-i', file, '-ac', '1', '-ar', String(RATE), '-f', 'f32le', '-'],
    { maxBuffer: 1 << 30 });
  const s = new Float32Array(raw.buffer, raw.byteOffset, raw.length / 4);
  const n = Math.floor(RATE * HOP), env = [];
  for (let i = 0; i + n <= s.length; i += n) {
    let e = 0;
    for (let j = i; j < i + n; j++) e += s[j] * s[j];
    env.push(10 * Math.log10(e / n + 1e-12));
  }
  return env;
}
const median = a => { const b = [...a].sort((x, y) => x - y); return b[Math.floor(b.length / 2)] ?? -120; };
const ff = args => execFileSync('ffmpeg', ['-v', 'error', '-y', ...args]);

if (mode === 'loop') {
  const len = Number(a1 ?? 40), fade = Number(a2 ?? 3);
  const env = envelope(src), total = env.length * HOP;
  const want = Math.min(len, total - fade - 1);
  if (want < 8) throw new Error(`${src}: only ${total.toFixed(1)} s, too short to loop`);
  // Score each window by how far its loudest second rises over its median: lower is steadier.
  const per = Math.round(1 / HOP), secs = [];
  for (let i = 0; i + per <= env.length; i += per) secs.push(Math.max(...env.slice(i, i + per)));
  const w = Math.ceil(want + fade);
  let best = 0, bestScore = Infinity;
  for (let s = Math.min(2, Math.max(0, secs.length - w)); s + w <= secs.length; s++) {
    const win = secs.slice(s, s + w);
    // Steady, and not a near-silent stretch of a recording that is mostly louder.
    const score = Math.max(...win) - median(win) + Math.max(0, median(secs) - 6 - median(win)) * 2;
    if (score < bestScore) { bestScore = score; best = s; }
  }
  const t0 = best, L = want;
  // body = [t0+fade, t0+L]; joint = tail [t0+L, t0+L+fade] fading out mixed with head [t0, t0+fade] fading in.
  // Played as body + joint, the end flows into the start exactly where the recording itself continues.
  ff(['-i', src, '-filter_complex',
    `[0:a]aformat=sample_rates=44100:channel_layouts=stereo,asplit=3[a][b][c];` +
    `[a]atrim=${t0 + fade}:${t0 + L},asetpts=N/SR/TB[body];` +
    `[b]atrim=${t0 + L}:${t0 + L + fade},asetpts=N/SR/TB,afade=t=out:d=${fade}:curve=qsin[tail];` +
    `[c]atrim=${t0}:${t0 + fade},asetpts=N/SR/TB,afade=t=in:d=${fade}:curve=qsin[head];` +
    `[tail][head]amix=inputs=2:normalize=0[joint];[body][joint]concat=n=2:v=0:a=1,` +
    `aresample=44100[o]`, '-map', '[o]', '-c:a', 'pcm_f32le', out + '.wav']);
  // One fixed gain for the whole loop (a changing gain would leave a step at the seam): mean -30 dB, peak at most -4.
  const det = spawnSync('ffmpeg', ['-i', out + '.wav', '-af', 'volumedetect', '-f', 'null', '-']).stderr.toString();
  const mean = Number((det.match(/mean_volume: (-?[0-9.]+) dB/) || [0, -30])[1]), peak = Number((det.match(/max_volume: (-?[0-9.]+) dB/) || [0, -4])[1]);
  const gain = Math.min(-30 - mean, -4 - peak);
  ff(['-i', out + '.wav', '-af', `volume=${gain.toFixed(2)}dB`, '-c:a', 'libvorbis', '-q:a', '2', out]);
  fs.unlinkSync(out + '.wav');
  console.log(`loop ${out}: ${t0}s..${t0 + L}s of ${total.toFixed(1)}s, score ${bestScore.toFixed(1)} dB`);
} else if (mode === 'shots') {
  const count = Number(a1 ?? 3), len = Number(a2 ?? 3), gap = Number(a3 ?? 2);
  const env = envelope(src), floor = median(env), cands = [];
  // An onset: a block well above the floor and clearly louder than the 300 ms before it.
  for (let i = 1; i < env.length - 2; i++) {
    const before = Math.max(...env.slice(Math.max(0, i - 6), i));
    if (env[i] > floor + 12 && env[i] - before > 6) cands.push({ i, rise: env[i] - floor });
  }
  cands.sort((x, y) => y.rise - x.rise);
  const picked = [];
  for (const c of cands) {
    const t = c.i * HOP;
    if (t + Math.min(len, 0.3) > env.length * HOP) continue;
    if (picked.every(p => Math.abs(p.t - t) > len + gap)) picked.push({ t, rise: c.rise });
    if (picked.length >= count) break;
  }
  if (!picked.length) {
    // Slow sounds (whale calls, reverb swells) have no sharp onset: take the loudest separate stretches instead.
    const w = Math.round(len / HOP), wins = [];
    for (let i = 0; i + w <= env.length; i += Math.max(1, Math.round(w / 4))) {
      const seg = env.slice(i, i + w); wins.push({ t: i * HOP, rise: seg.reduce((a, b) => a + b, 0) / w - floor });
    }
    wins.sort((x, y) => y.rise - x.rise);
    for (const c of wins) { if (picked.every(p => Math.abs(p.t - c.t) > len + gap)) picked.push(c); if (picked.length >= count) break; }
  }
  if (!picked.length) throw new Error(`${src}: no clear events (floor ${floor.toFixed(1)} dB)`);
  picked.sort((x, y) => x.t - y.t).forEach((p, k) => {
    const st = Math.max(0, p.t - 0.06), f = `${out}${k + 1}.ogg`;
    ff(['-ss', String(st), '-t', String(len), '-i', src, '-af',
      `aformat=channel_layouts=stereo,pan=mono|c0=0.5*c0+0.5*c1,highpass=f=40,afade=t=in:d=0.01,` +
      `afade=t=out:st=${len * 0.55}:d=${len * 0.45},aresample=44100`, '-c:a', 'pcm_f32le', f + '.wav']);
    // Second pass: set the peak to -6 dB.
    const det = spawnSync('ffmpeg', ['-i', f + '.wav', '-af', 'volumedetect', '-f', 'null', '-']).stderr.toString();
    const peak = Number((det.match(/max_volume: (-?[0-9.]+) dB/) || [0, 0])[1]);
    ff(['-i', f + '.wav', '-af', `volume=${(-6 - peak).toFixed(2)}dB`, '-c:a', 'libvorbis', '-q:a', '4', f]);
    fs.unlinkSync(f + '.wav');
    console.log(`shot ${f}: at ${st.toFixed(2)}s, +${p.rise.toFixed(1)} dB over floor`);
  });
} else {
  console.error('usage: node cut-sounds.mjs loop <in> <out.ogg> [seconds] [fade] | shots <in> <outPrefix> [count] [seconds] [minGap]');
  process.exit(2);
}
