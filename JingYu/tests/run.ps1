$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$source = Join-Path $root 'app/src/main/java/cn/jingyu/app'
$classes = Join-Path $root 'build/signal-tests'
New-Item -ItemType Directory -Force $classes | Out-Null
$jdk = Join-Path $env:JAVA_HOME 'bin'
$android = Join-Path $env:ANDROID_HOME 'platforms/android-36/android.jar'
$tests = @('SpectrumAnalyzerTest','ForecastTest','ProbeSignalTest','ToneTrialTest','BackgroundFilterTest','BandPredictorTest','SceneReportTest')
$files = @('SpectrumAnalyzer','Forecast','AcousticProbe','ToneTrial','BackgroundFilter','BandPredictor','SceneReport') | ForEach-Object { "$source/$_.java" }
$files += $tests | ForEach-Object { "$PSScriptRoot/$_.java" }
& "$jdk/javac" -encoding UTF-8 -d $classes -cp $android $files
if ($LASTEXITCODE) { throw 'Compilation failed' }
foreach ($test in $tests) {
    & "$jdk/java" -cp $classes "cn.jingyu.app.$test"
    if ($LASTEXITCODE) { throw "$test failed" }
}
