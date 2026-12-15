// Rewrites the ambient events in Terra Vasta's sounds.json from the files in sounds/ambient (music stays as it is),
// and points vanilla's underwater loop at sounds/ambient/underwater.
//   node gen-sounds-json.mjs <assets dir (holds terravasta/ and minecraft/)>
import fs from 'node:fs';
import path from 'node:path';

const assets = process.argv[2];
const amb = path.join(assets, 'terravasta/sounds/ambient');
const tvFile = path.join(assets, 'terravasta/sounds.json'), mcFile = path.join(assets, 'minecraft/sounds.json');
const files = d => fs.existsSync(path.join(amb, d))
  ? fs.readdirSync(path.join(amb, d)).filter(f => f.endsWith('.ogg')).sort().map(f => `terravasta:ambient/${d}/${f.slice(0, -4)}`) : [];

// One-shots: event -> [folder, file prefix, volume, subtitle].
const shots = {
  'ambient.cave.drip': ['cave', 'drip_', 0.35, true],
  'ambient.cave.echo': ['cave', 'echo_', 0.3, true],
  'ambient.ocean.whale': ['ocean', 'whale_', 0.12, true],
  'ambient.ice.creak': ['ice', 'creak_', 0.35, true],
  'ambient.ice.crack': ['ice', 'crack_', 0.4, true],
  'ambient.night.owl': ['night', 'owl_', 0.3, true],
};
const old = JSON.parse(fs.readFileSync(tvFile, 'utf8'));
const out = {};
for (const [ev, [dir, pre, vol, sub]] of Object.entries(shots)) {
  const s = files(dir).filter(n => n.split('/').pop().startsWith(pre));
  if (!s.length) throw new Error(`no files for ${ev}`);
  out[ev] = { ...(sub ? { subtitle: `subtitles.terravasta.${ev}` } : {}), sounds: s.map(name => ({ name, volume: vol })) };
}
// Beds: bed/<name>N.ogg -> ambient.bed.<name>; streamed (long loops), full volume (Ambience.java sets the level).
const beds = {};
for (const n of files('bed')) beds[n.split('/').pop().replace(/[0-9]+$/, '')] = [...(beds[n.split('/').pop().replace(/[0-9]+$/, '')] ?? []), n];
for (const [b, s] of Object.entries(beds)) out[`ambient.bed.${b}`] = { sounds: s.map(name => ({ name, stream: true })) };
for (const [k, v] of Object.entries(old)) if (k.startsWith('music.')) out[k] = v;
fs.writeFileSync(tvFile, JSON.stringify(out, null, 2) + '\n');

const uw = files('underwater');
if (uw.length) {
  const mc = JSON.parse(fs.readFileSync(mcFile, 'utf8'));
  mc['ambient.underwater.loop'] = { replace: true, sounds: uw.map(name => ({ name, stream: true, volume: 0.7 })) };
  fs.writeFileSync(mcFile, '{\n' + Object.entries(mc).map(([k, v]) => `  ${JSON.stringify(k)}: ${JSON.stringify(v)}`).join(',\n') + '\n}\n');
}
console.log(Object.entries(out).filter(([k]) => k.startsWith('ambient')).map(([k, v]) => `${k}: ${v.sounds.length}`).join('\n'));
console.log(`ambient.underwater.loop: ${uw.length}`);
