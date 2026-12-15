// Writes SOUND_SOURCES.md from the download manifest and the recipe (make-ambience-1.7.1.sh), and prints the credit
// sentence for the mod description.  node gen-sound-sources.mjs <manifest.json> <recipe.sh> <out.md>
import fs from 'node:fs';
const [manF, recF, outF] = process.argv.slice(2);
const man = JSON.parse(fs.readFileSync(manF, 'utf8'));
const uses = {};
for (const m of fs.readFileSync(recF, 'utf8').matchAll(/(?:loop|shots) ([a-z_]+\/[a-z_0-9]+) ([0-9]+)/g))
  (uses[m[2]] ??= []).push(m[1]);
const lic = e => (e.license || '').includes('zero') ? '[CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/)' : e.license || 'unknown';
const names = { cave: 'Caves', ocean: 'Ocean', whale: 'Whale calls', ice: 'Frozen oceans', day: 'Day on land', night: 'Night on land', wind: 'Mountains' };
let md = `# Terra Vasta sound sources

Every ambient sound in Terra Vasta 1.7.1 is cut from a recording on [Freesound.org](https://freesound.org) released
under CC0 1.0 (public domain dedication). CC0 needs no credit, but the recordists are credited here and in the mod
description anyway. Thank you all.

The clips were taken from the HQ preview each public Freesound page plays (128 kbps); the full-quality originals need a
Freesound login and were not downloaded. They were cut, looped and levelled by \`tools/cut-sounds.mjs\` with the recipe in
\`tools/make-ambience-1.7.1.sh\`. "Used as" names the files under \`assets/terravasta/sounds/ambient/\` (\`bed/\` loops,
\`underwater/\` plays as the vanilla underwater loop, the rest are one-shots).

`;
for (const [cat, title] of Object.entries(names)) {
  md += `## ${title}\n\n| Title | Recordist | Source | License | Used as |\n|---|---|---|---|---|\n`;
  for (const e of man.filter(x => x.cat === cat))
    md += `| ${(e.title || '?').replace(/\|/g, '/')} | ${e.author || '?'} | ${e.url || 'https://freesound.org/s/' + e.id + '/'} | ${lic(e)} | ${(uses[e.id] || ['not used']).join(', ')} |\n`;
  md += '\n';
}
md += `## Music\n\nThe background music (\`assets/terravasta/sounds/music/\`) is CC0 from OpenGameArt.org; its credits are in the mod description.\n`;
fs.writeFileSync(outF, md);
const authors = [...new Set(man.filter(e => uses[e.id]).map(e => e.author))].sort((a, b) => a.localeCompare(b, 'en', { sensitivity: 'base' }));
console.log(`USED ${Object.keys(uses).length} clips, ${authors.length} recordists; non-CC0 used: ${man.filter(e => uses[e.id] && !(e.license || '').includes('zero')).length}`);
console.log('AUTHORS ' + authors.join(', '));
