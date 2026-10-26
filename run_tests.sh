#!/bin/bash
set -e

DIR="$( cd "$( dirname "${BASH_SOURCE[0]}" )" >/dev/null 2>&1 && pwd )"
cd "$DIR"

PLUGIN_PATH="/Library/Developer/CommandLineTools/usr/lib/swift/host/plugins/testing/libTestingMacros.dylib"

if [ -f "$PLUGIN_PATH" ]; then
    swift test \
      -Xswiftc -Xfrontend -Xswiftc -load-resolved-plugin \
      -Xswiftc -Xfrontend -Xswiftc "$PLUGIN_PATH##TestingMacros" "$@"
else
    swift test "$@"
fi
