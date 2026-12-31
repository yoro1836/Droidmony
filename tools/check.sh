#!/bin/sh
# check.sh: what must never get into the repository: firmware, packages, keys, built programs (but for Droidmony Tools, tools/inside.py), large files; and workflows that name an action by anything but its commit. And whether the texts are in order in every language (texts.py), and what is written about the releases (notes.py)
cd "$(dirname "$0")/.." || exit 1; N=0; bad() { echo "$1"; N=1; }
for f in $(git ls-files | grep -iE '\.(zip|img|hap|hsp|app|apk|aab|jks|keystore|p12|pfx|pem|key|der|so|bin|o|a)$|(^|/)(local\.env|passphrase[^/]*)$|\.tee/' | grep -vx 'tools/inside.zip'); do bad "does not belong here: $f"; done
for f in $(git ls-files); do [ -f "$f" ] && [ ! -L "$f" ] || continue
  [ "$(wc -c < "$f")" -le 1048576 ] || bad "larger than 1 MB: $f"
  [ "$(head -c 4 "$f" | od -An -tx1 | tr -d ' \n')" != 7f454c46 ] || bad "a built program: $f"
done
K='-----BEGIN [A-Z ]*PRIVATE'; F=$(git grep -lE -e "$K KEY-----"); [ -z "$F" ] || bad "a private key: $F"
F=$(grep -rnE '^[ -]*uses: ' .github | grep -vE 'uses: (\./|[^ @]+@[0-9a-f]{40} # v)'); [ -z "$F" ] || bad "not named by commit: $F"
F=$(git grep -nE '^(<<<<<<< |>>>>>>> )'); [ -z "$F" ] || bad "a merge that was not finished: $F"
python3 tools/texts.py || bad "the texts of the app are not in order (see above; docs/translating.md)"
F=$(python3 tools/notes.py docs/notes/*.md) || bad "what is written about a release has not its form (docs/releasing.md): $F"
[ $N = 0 ] && echo "nothing that does not belong here"; exit $N
