#!/bin/sh
# release.sh TAG: may this tag become a release? Says everything that is missing. The conditions are written down in docs/releasing.md; .github/workflows/release.yml asks before it builds
# On GitHub also: WHO pushed it, OWNER of the repository, R its name (owner/name), GH_TOKEN
cd "$(dirname "$0")/.." || exit 1; T=$1; G=app/build.gradle.kts; N=0; bad() { echo "${GITHUB_ACTIONS:+::error::}$1"; N=1; }
name() { sed -n 's/.*versionName = "\([^"]*\)".*/\1/p'; }; code() { k=$(git show "$1:$G" 2> /dev/null | sed -n 's/.*versionCode = \([0-9][0-9]*\).*/\1/p'); [ -n "$k" ] && echo "$k" || git rev-list --count "$1" 2> /dev/null; }
echo "$T" | grep -qxE 'v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)' || { bad "a release's tag is v1.2.3, not $T"; exit 1; }
C=$(git rev-parse -q --verify "refs/tags/$T^{commit}") || { bad "there is no tag $T here"; exit 1; }
V=$(git show "$C:$G" | name); K=$(code "$C")
[ "$T" = "v$V" ] || bad "the tag is $T, but versionName is $V"
M=refs/remotes/origin/main; git rev-parse -q --verify "$M" > /dev/null || M=refs/heads/main
git merge-base --is-ancestor "$C" "$M" || bad "the tagged commit is not in main"
for t in $(git tag -l 'v*'); do [ "$t" != "$T" ] || continue; k=$(code "$t"); [ -z "$k" ] || [ "${K:-0}" -gt "$k" ] || bad "versionCode $K is not larger than $k of $t: Android would refuse the update"; done
git cat-file -e "$C:docs/notes/$V.md" 2> /dev/null || bad "docs/notes/$V.md, what is new in it, is missing"
F=$(git show "$C:docs/notes/$V.md" 2> /dev/null | python3 tools/notes.py -) || bad "docs/notes/$V.md has not the form the app can show: $F"
F=$(python3 tools/inside.py known 2>&1) || bad "a release has Droidmony Tools in it: ${F#::error::}"
if [ -n "$R" ]; then
  [ "$WHO" = "$OWNER" ] || bad "only $OWNER makes releases, not $WHO"
  [ "$(gh api "repos/$R" --jq .private)" = false ] || bad "the repository is not public: nobody could be asked for the approval"
  gh api "repos/$R/environments/release" --jq '.protection_rules[] | select(.type == "required_reviewers") | .reviewers[].reviewer.login' 2> /dev/null | grep -qx "$OWNER" || bad "nobody has to approve the release: sh tools/github.sh"
  [ "$(gh release view "$T" -R "$R" --json isDraft --jq .isDraft 2> /dev/null)" != false ] || bad "$T is published already"
else D=$(sh tools/draft.sh "$T") || bad "$D"; fi # on GitHub this job may not see drafts: there the job that publishes looks
[ $N = 0 ] && echo "$T can be released: version $V, code $K"; exit $N
