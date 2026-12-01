# Serveur de synthese vocale ColonyLife (voix Windows OneCore).
# Entree (une ligne par demande) : voix<TAB>hauteur<TAB>vitesse<TAB>fichierSortie<TAB>texteBase64
# Sortie : OK ou ERR <message>
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$null = [Windows.Media.SpeechSynthesis.SpeechSynthesizer, Windows.Media.SpeechSynthesis, ContentType = WindowsRuntime]
$null = [Windows.Storage.Streams.DataReader, Windows.Storage.Streams, ContentType = WindowsRuntime]
$asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
    $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]
function Wait-Op($op, $type) { $t = $asTask.MakeGenericMethod($type).Invoke($null, @($op)); $t.Wait(); $t.Result }

$synth = New-Object Windows.Media.SpeechSynthesis.SpeechSynthesizer
$voices = @{}
foreach ($v in [Windows.Media.SpeechSynthesis.SpeechSynthesizer]::AllVoices) { $voices[$v.DisplayName] = $v }
[Console]::Out.WriteLine('READY ' + (($voices.Keys | Where-Object { $voices[$_].Language -like 'fr*' }) -join ','))
[Console]::Out.Flush()

while ($null -ne ($line = [Console]::In.ReadLine())) {
    try {
        $p = $line.Split("`t")
        $text = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($p[4]))
        $text = [Security.SecurityElement]::Escape($text)
        if ($voices.ContainsKey($p[0])) { $synth.Voice = $voices[$p[0]] }
        $ssml = "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='fr-FR'><prosody pitch='$($p[1])' rate='$($p[2])'>$text</prosody></speak>"
        $stream = Wait-Op ($synth.SynthesizeSsmlToStreamAsync($ssml)) ([Windows.Media.SpeechSynthesis.SpeechSynthesisStream])
        $size = [uint32]$stream.Size
        $reader = New-Object Windows.Storage.Streams.DataReader($stream.GetInputStreamAt(0))
        $null = Wait-Op ($reader.LoadAsync($size)) ([uint32])
        $bytes = New-Object byte[] $size
        $reader.ReadBytes($bytes)
        [IO.File]::WriteAllBytes($p[3], $bytes)
        $reader.Dispose(); $stream.Dispose()
        [Console]::Out.WriteLine('OK')
    } catch {
        [Console]::Out.WriteLine('ERR ' + $_.Exception.Message.Replace("`n", ' '))
    }
    [Console]::Out.Flush()
}
