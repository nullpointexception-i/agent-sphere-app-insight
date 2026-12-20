#!/usr/bin/env node
// Consistency checks for the local Markdown issue tracker (.scratch/).
// Usage: node scripts/check-tracker.mjs [feature-dir ...]
// Checks:
//   1. Status header vs acceptance state: resolved tickets must have no
//      unchecked boxes; claimed tickets with all boxes checked AND an Answer
//      section are flagged as stale (the ticket-09 drift pattern).
//   2. Commit SHAs referenced in map.md exist (insight repo, then the local
//      AS repo as fallback; unknown SHAs are warnings, not failures).
// Exit code 1 on any FAIL; warnings alone exit 0.
import { readFileSync, readdirSync, existsSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { join } from 'node:path';

const roots = process.argv.slice(2).length
  ? process.argv.slice(2)
  : readdirSync('.scratch', { withFileTypes: true })
      .filter((d) => d.isDirectory())
      .map((d) => join('.scratch', d.name));

const AS_REPO = process.env.AS_REPO_PATH ?? 'C:/D/my_work/agent-sphere';
let failures = 0;
let warnings = 0;

const fail = (msg) => { failures += 1; console.log(`FAIL ${msg}`); };
const warn = (msg) => { warnings += 1; console.log(`WARN ${msg}`); };
const ok = (msg) => console.log(`PASS ${msg}`);

function shaExists(sha) {
  for (const repo of ['.', AS_REPO]) {
    if (!existsSync(join(repo, '.git'))) continue;
    try {
      execFileSync('git', ['-C', repo, 'cat-file', '-e', `${sha}^{commit}`], { stdio: 'ignore' });
      return true;
    } catch { /* try next repo */ }
  }
  return false;
}

for (const root of roots) {
  const issuesDir = join(root, 'issues');
  if (existsSync(issuesDir)) {
    for (const file of readdirSync(issuesDir).filter((f) => f.endsWith('.md'))) {
      const path = join(issuesDir, file);
      const text = readFileSync(path, 'utf8');
      const status = text.match(/\*{0,2}Status:\*{0,2}\s*(\S+)/)?.[1];
      if (!status) { warn(`${path}: no Status header`); continue; }
      const boxes = [...text.matchAll(/^- \[([ x])\]/gm)].map((m) => m[1]);
      const unchecked = boxes.filter((b) => b !== 'x').length;
      const hasAnswer = /^## Answer/m.test(text);
      if (status === 'resolved' && unchecked > 0) {
        fail(`${path}: resolved but ${unchecked} unchecked acceptance box(es)`);
      } else if (status === 'claimed' && boxes.length > 0 && unchecked === 0 && hasAnswer) {
        warn(`${path}: claimed but all boxes checked and Answer present — stale status?`);
      } else {
        ok(`${path}: ${status}`);
      }
    }
  }
  const mapPath = join(root, 'map.md');
  if (existsSync(mapPath)) {
    const shas = new Set(
      [...readFileSync(mapPath, 'utf8').matchAll(/`([0-9a-f]{7,40})`/g)].map((m) => m[1]),
    );
    for (const sha of shas) {
      if (shaExists(sha)) ok(`${mapPath}: ${sha} resolves`);
      else warn(`${mapPath}: ${sha} not found in insight or AS repo (external or typo?)`);
    }
  }
}

console.log(`${failures} failure(s), ${warnings} warning(s)`);
process.exitCode = failures > 0 ? 1 : 0;
