$ErrorActionPreference='Stop'
$game=(Resolve-Path "$PSScriptRoot/../..").Path
$cp="$game/starsector-core/*;"+((Get-ChildItem "$game/mods" -Filter *.jar -Recurse | Where-Object { $_.Directory.Parent.Name -in 'Nexerelin','LazyLib','MagicLib','LunaLib' }).FullName -join ';')
$classes=New-Item -ItemType Directory (Join-Path $env:TEMP ("rebels-"+[guid]::NewGuid()))
& javac -encoding UTF-8 -proc:none --release 17 -cp $cp -d $classes.FullName (Get-ChildItem "$PSScriptRoot/src" -Recurse -Filter *.java).FullName
if($LASTEXITCODE){throw 'Compile failed'}
& jar cf "$PSScriptRoot/jars/Rebels.jar" -C $classes.FullName .
if($LASTEXITCODE){throw 'Packaging failed'}
if(Test-Path "$PSScriptRoot/tests/Trials.java"){
 & javac -proc:none -cp "$($classes.FullName);$cp" -d $classes.FullName "$PSScriptRoot/tests/Trials.java"
 if($LASTEXITCODE){throw 'Test compile failed'}
 & java -ea -cp "$($classes.FullName);$cp" upa.Trials
 if($LASTEXITCODE){throw 'Test failure'}
}
& javac -proc:none -cp "$($classes.FullName);$cp" -d $classes.FullName "$PSScriptRoot/tests/Outcomes.java" "$PSScriptRoot/tests/Cadence.java" "$PSScriptRoot/tests/Survival.java" "$PSScriptRoot/tests/CheckPopulation.java" "$PSScriptRoot/tests/Coordination.java" "$PSScriptRoot/tests/UndergroundTrial.java" "$PSScriptRoot/tests/BattleTrial.java" "$PSScriptRoot/tests/TrainTrial.java" "$PSScriptRoot/tests/WardTrial.java" "$PSScriptRoot/tests/WarIconTrial.java" "$PSScriptRoot/tests/FirstFront.java" "$PSScriptRoot/tests/Migration.java" "$PSScriptRoot/tests/SupportBand.java" "$PSScriptRoot/tests/WarStoryTrial.java" "$PSScriptRoot/tests/CollapseTrial.java" "$PSScriptRoot/tests/TradeAid.java" "$PSScriptRoot/tests/WarReport.java" "$PSScriptRoot/tests/FoundingTrial.java" "$PSScriptRoot/tests/WarEconomyTrial.java" "$PSScriptRoot/tests/AidTrial.java" "$PSScriptRoot/tests/LoyaltyTrial.java" "$PSScriptRoot/tests/SaveTrial.java" "$PSScriptRoot/tests/TalkTrial.java" "$PSScriptRoot/tests/FoundingWordsTrial.java" "$PSScriptRoot/tests/RunCellTrial.java" "$PSScriptRoot/tests/SmallArmsTrial.java" "$PSScriptRoot/tests/ContrabandTrial.java" "$PSScriptRoot/tests/GunmenTrial.java" "$PSScriptRoot/tests/TraitTrial.java" "$PSScriptRoot/tests/ShipsTrial.java" "$PSScriptRoot/tests/CalledOffTrial.java" "$PSScriptRoot/tests/DoubleTrial.java" "$PSScriptRoot/tests/ChronicleTrial.java" "$PSScriptRoot/tests/SmugglerTrial.java" "$PSScriptRoot/tests/WarTrial.java" "$PSScriptRoot/tests/HomeTrial.java" "$PSScriptRoot/tests/HomeGameTrial.java" "$PSScriptRoot/tests/SwitchTrial.java" "$PSScriptRoot/tests/GrowthTrial.java" "$PSScriptRoot/tests/NationSim.java" "$PSScriptRoot/tests/QueueSim.java" "$PSScriptRoot/tests/LeadTrial.java" "$PSScriptRoot/tests/JobsTrial.java" "$PSScriptRoot/tests/KnownTrial.java" "$PSScriptRoot/tests/SettlerTrial.java" "$PSScriptRoot/tests/HandOverTrial.java" "$PSScriptRoot/tests/OutpostTrial.java" "$PSScriptRoot/tests/BarTrial.java" "$PSScriptRoot/tests/CellVoiceTrial.java" "$PSScriptRoot/tests/RuinTrial.java" "$PSScriptRoot/tests/TextTrial.java"
if($LASTEXITCODE){throw 'Extended test compile'}
& javac -proc:none -cp "$($classes.FullName);$cp" -d $classes.FullName "$PSScriptRoot/tests/UnifiedTrial.java" "$PSScriptRoot/tests/SabotageTrial.java" "$PSScriptRoot/tests/RemnantTrial.java" "$PSScriptRoot/tests/RaidTrial.java" "$PSScriptRoot/tests/NationsTrial.java" "$PSScriptRoot/tests/FinalBattleTrial.java" "$PSScriptRoot/tests/AllianceTrial.java" "$PSScriptRoot/tests/AirTrial.java"
if($LASTEXITCODE){throw 'Unified trial compile failed'}
# Underground ledger/personnel conservation, ground-battle accounting and the ward command grammar run on every build.
# TradeAid pins black-market trade aid (credit bounds, buy-back immunity, never the player's own council, one slot a month).
# WarReport pins the two-bar Dispatch load migration (0-200/0-500 entries onto 0-100) and the row/bar identity.
# Migration pins the unified-Support and step-2 facility save migrations; SupportBand is the seeded sector yardstick: its
# invariants (books, personnel, Support 0-100) and, since step 2, its strength-ratio median (0.5-1.0) and below-0.25
# share (<=25%) fail the build; the remaining band lines are measurements reported.
# Every trial is its own process and none writes a file, so they run a few at a time.
$trials=[ordered]@{'upa.UnifiedTrial'=$PSScriptRoot;'upa.SabotageTrial'=$PSScriptRoot;'upa.RemnantTrial'='';'upa.RaidTrial'=$PSScriptRoot;'upa.NationsTrial'=$PSScriptRoot;'upa.FinalBattleTrial'='';'upa.AllianceTrial'=$PSScriptRoot;'upa.Coordination'="$PSScriptRoot/data/config/upa.json"}
# The game refuses to start on a repeated id, and nothing else here reads these files the way it does.
foreach($table in 'rules','commodities','industries','market_conditions'){
  $twice=Import-Csv "$PSScriptRoot/data/campaign/$table.csv"|Where-Object{$_.id -and !$_.id.StartsWith('#')}|Group-Object id|Where-Object Count -gt 1
  if($twice){throw "$table.csv repeats: $($twice.Name -join ', ')"}
}
foreach($test in 'CheckPopulation','upa.TrainTrial','upa.Outcomes','upa.Cadence','upa.Survival','upa.UndergroundTrial','upa.BattleTrial','upa.WardTrial','upa.WarIconTrial','upa.FirstFront','upa.Migration','upa.SupportBand','upa.CollapseTrial','upa.TradeAid','upa.WarReport','upa.FoundingTrial','upa.WarEconomyTrial','upa.AidTrial','upa.LoyaltyTrial','upa.AirTrial','upa.WarStoryTrial','upa.SaveTrial','upa.TalkTrial','upa.FoundingWordsTrial','upa.RunCellTrial','upa.SmallArmsTrial','upa.ContrabandTrial','upa.GunmenTrial','upa.TraitTrial','upa.ShipsTrial','upa.CalledOffTrial','upa.DoubleTrial','upa.ChronicleTrial','upa.SmugglerTrial','upa.WarTrial','upa.HomeTrial','upa.HomeGameTrial','upa.SwitchTrial','upa.GrowthTrial','upa.NationSim','upa.QueueSim','upa.LeadTrial','upa.JobsTrial','upa.KnownTrial','upa.SettlerTrial','upa.HandOverTrial','upa.OutpostTrial','upa.BarTrial','upa.CellVoiceTrial','upa.RuinTrial','upa.TextTrial'){$trials[$test]=''}
$env:CLASSPATH="$($classes.FullName);$cp"
$opens='java.util','java.lang','java.text','java.lang.reflect'|ForEach-Object{"--add-opens=java.base/$_=ALL-UNNAMED"}
$running=@{};$failed=@()
function Complete-Trial([string]$name){
 $process=$running[$name];$process.WaitForExit();$running.Remove($name)
 Get-Content (Join-Path $classes.FullName "$name.out"),(Join-Path $classes.FullName "$name.err")|Where-Object{$_ -notmatch 'Security framework of XStream'}|Write-Output
 if($process.ExitCode){$script:failed+=$name}
}
foreach($test in $trials.Keys){
 # A smaller number where the PC is busy.
 $limit=if($env:REBELS_GATE_JOBS){[int]$env:REBELS_GATE_JOBS}else{5}
 while($running.Count -ge $limit){
  $done=@($running.Keys|Where-Object{$running[$_].HasExited})
  if($done.Count){foreach($name in $done){Complete-Trial $name}}else{Start-Sleep -Milliseconds 100}
 }
 $arguments=@('-ea','-Xmx512m')+$opens+'--add-opens=java.desktop/java.awt.font=ALL-UNNAMED'+"`"-Droot=$PSScriptRoot`""+$test
 if($trials[$test]){$arguments+="`"$($trials[$test])`""}
 $process=Start-Process java -ArgumentList $arguments -NoNewWindow -PassThru -RedirectStandardOutput (Join-Path $classes.FullName "$test.out") -RedirectStandardError (Join-Path $classes.FullName "$test.err")
 # Read once now: without it Windows PowerShell forgets the exit code when the process ends.
 $null=$process.Handle
 $running[$test]=$process
}
foreach($name in @($running.Keys)){Complete-Trial $name}
if($failed.Count){throw "Failed: $($failed -join ', ')"}
"PASS all $($trials.Count) trials"
