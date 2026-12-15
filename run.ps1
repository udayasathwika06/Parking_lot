$ErrorActionPreference = "Stop"

New-Item -ItemType Directory -Force -Path out | Out-Null
$sources = Get-ChildItem -Recurse -Filter *.java src | ForEach-Object { $_.FullName }
javac -d out $sources
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

java -cp out com.parkinglot.Main @args

