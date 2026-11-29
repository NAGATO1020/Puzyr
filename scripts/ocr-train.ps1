# Tesseract "rus" modelini (tessdata_best) çizgi roman yazısına göre ince ayarla eğitir ve ölçer.
# tesstrain'in yaptığı adımların aynısı (box → lstmf → lstmtraining --continue_from → --stop_training),
# Windows'ta WSL/make/Python olmadan, UB Mannheim Tesseract'ın eğitim araçlarıyla. Ayrıntı: scripts\ocr-train.md
#
#   scripts\ocr-train.ps1                                → yazı tipleriyle 4000 satır, 3000 adım, ölç
#   scripts\ocr-train.ps1 -Pages -PagesWeight 3          → ocr-samples'ın EĞİTİM sayfalarından satırlar da (split.tsv)
#   scripts\ocr-train.ps1 -Real C:\...\training          → telefonda düzeltilmiş örnekler de (.png + .gt.txt)
#   scripts\ocr-train.ps1 -SkipGen -SkipTrain -Name x    → sadece ocr-train\out\x modelini ölç
#
# Ölçüm her zaman sadece ölçüm sayfalarında (ocr-samples\split.tsv "test"); eski model de aynı sayfalarda.
# Çıktı: ocr-train\out\<Name>\rus.traineddata + rapor. Uygulamaya KOYMAZ.
param(
    [int]$Lines = 4000,
    [int]$Iterations = 3000,
    [double]$LearningRate = 0.0001,   # tesstrain'in ince ayar varsayılanı
    [switch]$Pages,                   # ocr-samples eğitim sayfalarından satırlar
    [int]$PagesWeight = 3,            # bu satırlar eğitim listesine kaç kez girer
    [string]$Real = "",
    [int]$Seed = 42,
    [string]$Name = "model",
    [string]$Tess = "C:\Program Files\Tesseract-OCR",
    [switch]$SkipGen,
    [switch]$SkipTrain,
    [switch]$SkipMeasure
)
$ErrorActionPreference = "Stop"
$root = Split-Path $PSScriptRoot -Parent
Set-Location $root
$work = Join-Path $root "ocr-train"
$gen = Join-Path $work "data\gen"
$pagesDir = Join-Path $work "data\pages"
$realDir = Join-Path $work "data\real"
$out = Join-Path $work "out"
$model = Join-Path $out $Name
$base = Join-Path $root "app\src\main\assets\tessdata\rus.traineddata"
$gradlew = Join-Path $root "gradlew.bat"
$tesseract = Join-Path $Tess "tesseract.exe"
$lstmtraining = Join-Path $Tess "lstmtraining.exe"
$combine = Join-Path $Tess "combine_tessdata.exe"
foreach ($t in @($tesseract, $lstmtraining, $combine)) { if (-not (Test-Path $t)) { throw "Bulunamadı: $t (UB Mannheim Tesseract kurulu mu? -Tess ile yol ver)" } }
New-Item -ItemType Directory -Force $out, $model | Out-Null

function Invoke-Native([string]$exe, [string[]]$argv) {
    & $exe @argv
    if ($LASTEXITCODE -ne 0) { throw "$exe çıkış kodu $LASTEXITCODE" }
}

# Gradle'ı cmd ile çalıştır (PowerShell 5.1 stderr'i hata sayıyor); çıktı log dosyasına
function Invoke-Gradle([string]$log, [string]$argv) {
    # Start-Process + WaitForExit: gradle daemon'u çıktı borusunu miras alırsa, `cmd /c` çıktısını okuyan PowerShell sonsuza dek bekler
    $p = Start-Process cmd -ArgumentList "/c `"`"$gradlew`" $argv > `"$log`" 2>&1`"" -NoNewWindow -PassThru
    $null = $p.Handle   # yoksa PowerShell 5.1'de ExitCode boş gelir
    $p.WaitForExit()
    return $p.ExitCode
}

# Her .png (yanında .box) için .lstmf; paralel
function New-Lstmf([string]$dir) {
    $todo = @(Get-ChildItem $dir -Filter *.png | Where-Object { -not (Test-Path ($_.FullName -replace '\.png$', '.lstmf')) } | ForEach-Object { $_.FullName })
    if ($todo.Count -eq 0) { return }
    Write-Host "lstmf: $($todo.Count) görüntü ($dir)"
    $n = [Math]::Max(1, [Math]::Min(8, [Environment]::ProcessorCount - 1))
    $jobs = for ($j = 0; $j -lt $n; $j++) {
        $part = @(for ($i = $j; $i -lt $todo.Count; $i += $n) { $todo[$i] })
        Start-Job -ArgumentList $tesseract, $part -ScriptBlock {
            param($tess, $files)
            foreach ($f in $files) { & $tess $f ($f -replace '\.png$', '') --psm 13 lstm.train 2>$null | Out-Null }
        }
    }
    $jobs | Wait-Job | Remove-Job
}

function Get-Lstmf([string]$dir) {
    if (-not (Test-Path $dir)) { return @() }
    return @(Get-ChildItem $dir -Filter *.lstmf | ForEach-Object { $_.FullName })
}

if (-not $SkipGen) {
    # 1. Yazı tipleriyle üretilen veri
    if (Test-Path $gen) { Remove-Item -Recurse -Force $gen }
    if (-not (Get-ChildItem (Join-Path $work "fonts") -Filter *.ttf -ErrorAction SilentlyContinue)) { throw "ocr-train\fonts\ boş: scripts\ocr-train.md'ye bak" }
    if ((Invoke-Gradle "$work\gen.log" ":samples:trainData -Plines=$Lines -Pseed=$Seed -Ptrainbuild -q") -ne 0) { throw "trainData başarısız: $work\gen.log" }
    New-Lstmf $gen
}

# Gerçek satırlar -SkipGen ile de yeniden çıkarılır (yeni sayfa eklenmiş olabilir)
if (-not $SkipTrain) {
    # 2. ocr-samples EĞİTİM sayfalarından satırlar (ölçüm sayfaları hiç girmez). Yeni sayfalar split.tsv'ye kendiliğinden eklenir.
    if ($Pages) {
        if ((Invoke-Gradle "$work\pages.log" ":samples:test --tests app.puzyr.RealLinesTest -Preallines=ocr-train/data/pages -Ptrainbuild -q") -ne 0) { throw "RealLinesTest başarısız: $work\pages.log" }
        $st = Get-Content (Join-Path $pagesDir "lines.tsv") -Encoding UTF8 | Select-Object -Skip 1 | ForEach-Object { ($_ -split "`t")[5] }
        Write-Host "Gerçek sayfa satırları: $(@($st | Where-Object { $_ -eq '+' }).Count) alındı, $(@($st | Where-Object { $_ -eq '-' }).Count) atıldı (zayıf eşleşme)"
        New-Lstmf $pagesDir
    }

    # 3. Telefonda elle düzeltilmiş örnekler (files/training/ biçimi)
    if ($Real) {
        if ((Resolve-Path $Real).Path -like "*ocr-samples*") { throw "ocr-samples için -Pages kullan (bölmeye uyar)" }
        if (Test-Path $realDir) { Remove-Item -Recurse -Force $realDir }
        New-Item -ItemType Directory -Force $realDir | Out-Null
        Copy-Item (Join-Path $Real "*.png"), (Join-Path $Real "*.gt.txt") $realDir
        if ((Invoke-Gradle "$work\real.log" ":samples:trainData -Pboxes=$realDir -Ptrainbuild -q") -ne 0) { throw "box yazılamadı: $work\real.log" }
        New-Lstmf $realDir
    }
}

if (-not $SkipTrain) {
    # 4. Listeler: yazı tipi verisinin %10'u doğrulama; gerçek satırlar sadece eğitimde, ağırlıklı
    $all = Get-Lstmf $gen
    if ($all.Count -lt 100) { throw "Çok az lstmf: $($all.Count)" }
    $rng = New-Object System.Random $Seed
    $all = @($all | Sort-Object { $rng.Next() })
    $nEval = [int]($all.Count * 0.1)
    $evalList = $all[0..($nEval - 1)]
    $trainList = @($all[$nEval..($all.Count - 1)])
    $pg = if ($Pages) { Get-Lstmf $pagesDir } else { @() }
    $rl = if ($Real) { Get-Lstmf $realDir } else { @() }
    for ($k = 0; $k -lt $PagesWeight; $k++) { $trainList += $pg }
    for ($k = 0; $k -lt 3; $k++) { $trainList += $rl }
    $trainList = @($trainList | Sort-Object { $rng.Next() })
    # LF satır sonu: lstmtraining CRLF'deki \r'yi dosya adına katıyor
    [IO.File]::WriteAllText((Join-Path $out "list.train"), (($trainList -join "`n") + "`n"))
    [IO.File]::WriteAllText((Join-Path $out "list.eval"), (($evalList -join "`n") + "`n"))
    Write-Host "Eğitim: $($trainList.Count) satır (yazı tipi $($all.Count - $nEval), sayfa $($pg.Count) x$PagesWeight, telefon $($rl.Count) x3), doğrulama: $($evalList.Count)"

    # 5. Başlangıç ağı: uygulamadaki tessdata_best rus; ince ayar (karakter seti aynı)
    Invoke-Native $combine @("-e", $base, (Join-Path $out "rus.lstm"))
    Get-ChildItem $out -Filter "rus_comic*checkpoint" -ErrorAction SilentlyContinue | Remove-Item
    Invoke-Native $lstmtraining @(
        "--model_output", (Join-Path $out "rus_comic"),
        "--continue_from", (Join-Path $out "rus.lstm"),
        "--traineddata", $base,
        "--train_listfile", (Join-Path $out "list.train"),
        "--eval_listfile", (Join-Path $out "list.eval"),
        "--learning_rate", "$LearningRate",
        "--max_iterations", "$Iterations",
        "--target_error_rate", "0.005"
    )
    # 6. En iyi noktadan kayan noktalı (best) model
    Invoke-Native $lstmtraining @(
        "--stop_training",
        "--continue_from", (Join-Path $out "rus_comic_checkpoint"),
        "--traineddata", $base,
        "--model_output", (Join-Path $model "rus.traineddata")
    )
    "Lines=$Lines Iterations=$Iterations LearningRate=$LearningRate Pages=$Pages PagesWeight=$PagesWeight Real=$Real Seed=$Seed" | Set-Content (Join-Path $model "settings.txt")
    Write-Host "Model: $model\rus.traineddata"
}

if (-not $SkipMeasure) {
    # 7. Ekran görüntüsü testi, sadece ölçüm sayfaları: önce eski, sonra yeni model, aynı kodla
    $rep = Join-Path $root "ocr-samples"
    if (-not (Test-Path (Join-Path $rep "transcripts.txt"))) { Write-Host "ocr-samples yok, ölçüm atlandı"; exit 0 }
    Write-Host "Ölçüm (test sayfaları): eski model..."
    Invoke-Gradle "$work\measure-old.log" ":samples:test --tests app.puzyr.SamplesTest -Psamples=1 -Psplit=test -Ptrainbuild -q" | Out-Null
    Write-Host "Ölçüm (test sayfaları): yeni model..."
    Invoke-Gradle "$work\measure-new.log" ":samples:test --tests app.puzyr.SamplesTest -Psamples=1 -Psplit=test -Ptessdata=ocr-train/out/$Name -Ptrainbuild -q" | Out-Null
    Copy-Item (Join-Path $rep "report-test.tsv") (Join-Path $model "report-old.tsv")
    Copy-Item (Join-Path $rep "report-model-test.tsv") (Join-Path $model "report.tsv")
    function Get-Mean([string]$f) {
        $l = Get-Content $f -Encoding UTF8 | Where-Object { $_ -like "ORTALAMA*" } | Select-Object -First 1
        return ($l -split "`t")
    }
    $o = Get-Mean (Join-Path $model "report-old.tsv"); $n = Get-Mean (Join-Path $model "report.tsv")
    Write-Host ""
    Write-Host "Test sayfaları   bulma / isabet / F1"
    Write-Host "  eski model     $($o[1]) / $($o[2]) / $($o[3])"
    Write-Host "  yeni model     $($n[1]) / $($n[2]) / $($n[3])"
    $inv = [Globalization.CultureInfo]::InvariantCulture
    if ([double]::Parse($n[3], $inv) -gt [double]::Parse($o[3], $inv)) {
        Write-Host "Yeni model F1'i artırdı. Uygulamaya koymadan önce Faruk'a sor (telifli sayfalarla eğitildiyse APK ile dağıtılır)."
    } else {
        Write-Host "Yeni model F1'i artırmadı: uygulamaya KONMAZ."
    }
}
