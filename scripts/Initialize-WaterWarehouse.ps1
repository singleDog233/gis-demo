[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidatePattern('^[A-Za-z][A-Za-z0-9_]{0,62}$')]
    [string]$DatabaseName,
    [string]$HostName = 'localhost',
    [ValidateRange(1, 65535)]
    [int]$Port = 5432,
    [string]$UserName = $env:PGUSER,
    [switch]$CreateDatabase,
    [switch]$SeedDemo,
    [string]$AsOf
)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$psqlCommand = Get-Command psql -ErrorAction Stop
$connectionArguments = @('-X', '--no-password', '--host', $HostName, '--port', $Port, '--set', 'ON_ERROR_STOP=1')
if ($UserName) { $connectionArguments += @('--username', $UserName) }
if (-not $AsOf) {
    if ($SeedDemo) { $AsOf = '2026-12-01T02:42:00Z' }
    else { $AsOf = [DateTimeOffset]::UtcNow.ToString('o') }
}
$parsedAsOf = [DateTimeOffset]::Parse($AsOf)
$AsOf = $parsedAsOf.ToString('o')
function Invoke-DatabaseFile {
    param([string]$TargetDatabase, [string]$RelativeFile, [string[]]$ExtraArguments = @(), [switch]$InTransaction)
    $arguments = $connectionArguments + @('--dbname', $TargetDatabase)
    if ($InTransaction) { $arguments += '--single-transaction' }
    $arguments += $ExtraArguments
    $arguments += @('--file', (Join-Path $projectRoot $RelativeFile))
    & $psqlCommand.Source @arguments
    if ($LASTEXITCODE -ne 0) { throw "Database step failed: $RelativeFile (exit $LASTEXITCODE)" }
}
if ($CreateDatabase) {
    Invoke-DatabaseFile -TargetDatabase 'postgres' -RelativeFile 'database/00_create_database.sql' -ExtraArguments @('--set', "db_name=$DatabaseName")
}
Write-Host "Preparing warehouse in $HostName/$DatabaseName"
Invoke-DatabaseFile -TargetDatabase $DatabaseName -RelativeFile 'database/01_schema.sql' -InTransaction
if ($SeedDemo) {
    Invoke-DatabaseFile -TargetDatabase $DatabaseName -RelativeFile 'database/02_seed_demo.sql' -InTransaction
}
Invoke-DatabaseFile -TargetDatabase $DatabaseName -RelativeFile 'database/03_refresh.sql' -ExtraArguments @('--set', "as_of=$AsOf") -InTransaction
Write-Host "Warehouse ready. Metrics as of $AsOf"

