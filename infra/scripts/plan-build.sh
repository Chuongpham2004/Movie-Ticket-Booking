#!/usr/bin/env bash
# Decides what CI has to do: plan-build.sh IMAGE_PREFIX
# Prints lines for GITHUB_OUTPUT:
#   components  images to build: those whose tag is not in the registry
#   tasks       Gradle tasks that test them; empty when no Java service changed
#   system      false when a pull request only touches documentation
# A registry that does not answer counts as "not there", so the worst case is building everything.
set -euo pipefail
prefix="${1:?usage: plan-build.sh IMAGE_PREFIX}"
cd "$(dirname "$0")/../.."

# In a pull request HEAD is the merge commit, and its first parent is the target branch.
if [[ "${GITHUB_EVENT_NAME:-}" == pull_request ]]; then
  files="$(git diff --name-only HEAD^1 HEAD)"
  if ! grep -qvE '^docs/|\.md$' <<<"$files"; then
    printf '%s\n' components= tasks= system=false
    exit 0
  fi
fi

tags="$(bash infra/scripts/image-tags.sh)"
components=()
tasks=()
unchanged_java=0
unchanged_messaging=0
while read -r component tag; do
  if docker manifest inspect "$prefix/$component:$tag" >/dev/null 2>&1 </dev/null; then
    echo "unchanged  $component ($tag)" >&2
    [[ "$component" == web ]] && continue
    unchanged_java=1
    if grep -q ':libs:messaging' "services/$component/build.gradle"; then unchanged_messaging=1; fi
  else
    echo "build      $component ($tag)" >&2
    components+=("$component")
    [[ "$component" == web ]] || tasks+=(":services:$component:check" ":services:$component:bootJar")
  fi
done <<<"$tags"

# A changed library changes the tag of every service that uses it.
[[ "$unchanged_messaging" == 1 ]] || tasks+=(:libs:messaging:check)
[[ "$unchanged_java" == 1 ]] || tasks+=(:libs:web:check)

echo "components=${components[*]}"
echo "tasks=${tasks[*]}"
echo "system=true"
