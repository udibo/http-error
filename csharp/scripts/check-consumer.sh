#!/usr/bin/env bash
set -euo pipefail
dotnet pack --no-restore -c Release -o artifacts
python3 scripts/package-audit.py
root=$PWD
consumer=$(mktemp -d)
cd "$consumer"
export NUGET_PACKAGES="$consumer/packages"
cp "$root/global.json" .
dotnet new console --framework net10.0 --no-restore
for package in Udibo.HttpError Udibo.HttpError.AspNetCore; do
  dotnet add package "$package" --source "$root/artifacts"
done
sed -n '/^```csharp$/,/^```$/ { /^```/!p; }' "$root/README.md" > Program.cs
dotnet run --no-restore
