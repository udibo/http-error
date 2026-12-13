# C# HTTP errors

Run from this directory with the SDK in global.json. Run
`dotnet restore --locked-mode`, `dotnet format --verify-no-changes --no-restore`,
`dotnet test --no-restore --coverage --coverage-output-format cobertura`
and `bash scripts/check-consumer.sh`. Check dependency changes with
`python3 scripts/release-age.py`. Keep the API files, XML docs, export map
and decisions current. Shared behavior belongs in the repository vectors.
Never publish manually or enable releases.
