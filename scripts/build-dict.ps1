# Rusça sözlüğü uygulamaya gömülecek küçük dosyalara çevirir.
# Kaynak: OpenRussian.org verisi (CC BY-SA 4.0), github.com/Badestrand/russian-dictionary
# Sonra: python scripts/extend-dict-wiktionary.py <ru.jsonl>  (Wiktionary ile büyütür; bkz. o dosya)
# Çıktı:
#   app/src/main/assets/dict/lemmas.tsv  satır = sözlük biçimi: vurgulu \t tür \t bilgi \t İngilizce anlam
#   app/src/main/assets/dict/forms.tsv   satır = biçim (küçük harf, ё→е) \t lemmaNo:etiket:vurgulu|...   (sıralı, ikili arama için)
# Kullanım: .\scripts\build-dict.ps1   (indirme dahil, ~1-2 dk)
$ErrorActionPreference = "Stop"
$ProgressPreference = "SilentlyContinue"
$root = Split-Path $PSScriptRoot -Parent
$src = Join-Path $env:TEMP "puzyr-dict-src"
New-Item -ItemType Directory -Force $src | Out-Null
foreach ($f in "nouns", "verbs", "adjectives", "others") {
    if (-not (Test-Path "$src\$f.csv")) {
        Invoke-WebRequest "https://raw.githubusercontent.com/Badestrand/russian-dictionary/master/$f.csv" -OutFile "$src\$f.csv"
    }
}

$lemmas = New-Object System.Collections.Generic.List[string]
$forms = New-Object 'System.Collections.Generic.Dictionary[string,System.Collections.Generic.List[string]]' ([StringComparer]::Ordinal)

function Norm([string]$s) { return $s.Replace("'", "").Replace([string][char]0x301, "").ToLowerInvariant().Replace([string][char]0x451, [string][char]0x435) }
function Clean([string]$s) { return $s.Replace("|", "/").Replace("`t", " ").Replace(":", " ").Trim() }

function AddForm([int]$lemma, [string]$tag, [string]$value) {
    if ([string]::IsNullOrWhiteSpace($value)) { return }
    foreach ($v in $value.Split(",")) {
        $acc = $v.Trim().ToLowerInvariant()
        if ($acc.Length -eq 0 -or $acc.Contains(" ")) { continue }
        $key = Norm $acc
        $list = $null
        if (-not $forms.TryGetValue($key, [ref]$list)) { $list = New-Object System.Collections.Generic.List[string]; $forms[$key] = $list }
        # vurgu: "'" işaretinden önceki sesli harfin konumu; ё: konumu (yoksa -1)
        $plain = $acc.Replace("'", "")
        $q = $acc.IndexOf("'")
        $yo = $plain.IndexOf([char]0x451)
        $stress = if ($q -gt 0) { $q - 1 } else { $yo }
        $tagId = $script:tagIds[$tag]
        $e = "$lemma,$tagId,$stress,$yo"
        if (-not $list.Contains($e) -and $list.Count -lt 8) { $list.Add($e) }
    }
}

function Load([string]$file, [string]$pos, [scriptblock]$info, [string[]]$tagCols) {
    $lines = [IO.File]::ReadAllLines("$src\$file.csv", [Text.Encoding]::UTF8)
    $head = $lines[0].Split("`t")
    $ix = @{}; for ($i = 0; $i -lt $head.Length; $i++) { $ix[$head[$i]] = $i }
    for ($n = 1; $n -lt $lines.Length; $n++) {
        $c = $lines[$n].Split("`t")
        if ($c.Length -lt 3 -or $c[0].Length -eq 0) { continue }
        $id = $lemmas.Count
        $en = Clean ($c[$ix["translations_en"]])
        if ($en.Length -gt 120) { $en = $en.Substring(0, 120) }
        $lemmas.Add(($c[1].ToLowerInvariant(), $pos, (& $info $c $ix), $en) -join "`t")
        AddForm $id "lemma" $c[1]
        foreach ($t in $tagCols) { if ($ix.ContainsKey($t) -and $ix[$t] -lt $c.Length) { AddForm $id $t $c[$ix[$t]] } }
    }
}

$nounTags = "sg_nom", "sg_gen", "sg_dat", "sg_acc", "sg_inst", "sg_prep", "pl_nom", "pl_gen", "pl_dat", "pl_acc", "pl_inst", "pl_prep"
$verbTags = "imperative_sg", "imperative_pl", "past_m", "past_f", "past_n", "past_pl", "presfut_sg1", "presfut_sg2", "presfut_sg3", "presfut_pl1", "presfut_pl2", "presfut_pl3"
$adjTags = @("comparative", "superlative", "short_m", "short_f", "short_n", "short_pl")
foreach ($g in "m", "f", "n", "pl") { foreach ($k in "nom", "gen", "dat", "acc", "inst", "prep") { $adjTags += "decl_${g}_$k" } }
# Etiketler sayıyla saklanır; sıra Kotlin'deki Dictionary.TAGS ile AYNI olmalı
$allTags = @("lemma") + $nounTags + $verbTags + $adjTags
$script:tagIds = @{}; for ($i = 0; $i -lt $allTags.Length; $i++) { $script:tagIds[$allTags[$i]] = $i }

Load "others" "o" { param($c, $ix) "" } @()
Load "nouns" "n" { param($c, $ix) "$($c[$ix['gender']]),$($c[$ix['animate']]),$($c[$ix['indeclinable']])" } $nounTags
Load "verbs" "v" { param($c, $ix) "$($c[$ix['aspect']]),$(Norm $c[$ix['partner']])" } $verbTags
Load "adjectives" "a" { param($c, $ix) "" } $adjTags

# Şahıs zamirleri (sözlükte çekimleri yok)
$pron = @(
    @("я", "I", "я'", "меня'", "мне'", "меня'", "мно'й,мно'ю", "мне'"),
    @("ты", "you (informal)", "ты'", "тебя'", "тебе'", "тебя'", "тобо'й,тобо'ю", "тебе'"),
    @("он", "he, it", "о'н", "его',него'", "ему',нему'", "его',него'", "и'м,ни'м", "нём"),
    @("она", "she, it", "она'", "её,неё", "е'й,не'й", "её,неё", "е'й,не'й,е'ю,не'ю", "не'й"),
    @("оно", "it", "оно'", "его',него'", "ему',нему'", "его',него'", "и'м,ни'м", "нём"),
    @("мы", "we", "мы'", "на'с", "на'м", "на'с", "на'ми", "на'с"),
    @("вы", "you (plural, formal)", "вы'", "ва'с", "ва'м", "ва'с", "ва'ми", "ва'с"),
    @("они", "they", "они'", "и'х,ни'х", "и'м,ни'м", "и'х,ни'х", "и'ми,ни'ми", "ни'х"),
    @("себя", "oneself", "", "себя'", "себе'", "себя'", "собо'й,собо'ю", "себе'")
)
$cases = "nom", "gen", "dat", "acc", "inst", "prep"
foreach ($p in $pron) {
    $id = $lemmas.Count
    $lemmas.Add(($p[0], "p", "", $p[1]) -join "`t")
    for ($k = 0; $k -lt 6; $k++) { AddForm $id "sg_$($cases[$k])" $p[$k + 2] }
}

$keys = New-Object System.Collections.Generic.List[string]($forms.Keys)
$keys.Sort([StringComparer]::Ordinal)
$out = Join-Path $root "app\src\main\assets\dict"
New-Item -ItemType Directory -Force $out | Out-Null
$utf8 = New-Object System.Text.UTF8Encoding($false)
[IO.File]::WriteAllLines("$out\lemmas.tsv", $lemmas, $utf8)
$w = New-Object System.IO.StreamWriter("$out\forms.tsv", $false, $utf8)
$w.NewLine = "`n"
foreach ($k in $keys) { $w.WriteLine($k + "`t" + ($forms[$k] -join "|")) }
$w.Close()
"lemmas: $($lemmas.Count)  forms: $($keys.Count)"
Get-ChildItem $out | Select-Object Name, @{n = 'MB'; e = { [math]::Round($_.Length / 1MB, 1) } }
