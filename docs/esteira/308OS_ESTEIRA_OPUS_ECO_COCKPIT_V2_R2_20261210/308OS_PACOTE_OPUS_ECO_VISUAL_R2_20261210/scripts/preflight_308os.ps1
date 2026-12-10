<#
308OS R2 - Preflight informativo, SOMENTE LEITURA.
Nao altera repo, ROM, central, firmware ou git.
Uso: pwsh scripts/preflight_308os.ps1 -RepoPath 'C:\308OS'
#>
param([Parameter(Mandatory=$false)][string]$RepoPath='C:\308OS')
$ErrorActionPreference='Stop'
$base='028eeab548e25737bcb5ff691a912f79da38a029'
Write-Output "PACOTE 308OS R2 | baseline auditada: $base"
if (-not (Test-Path -Path $RepoPath -PathType Container)) { throw "Pasta do repositorio nao encontrada: $RepoPath" }
Push-Location -Path $RepoPath
try {
    $isRepo = git rev-parse --is-inside-work-tree 2>$null
    if ($isRepo -ne 'true') { throw 'Diretorio informado nao e repositorio Git.' }
    Write-Output ('HEAD: ' + (git rev-parse HEAD))
    Write-Output ('Branch: ' + (git branch --show-current))
    Write-Output ('origin/main local: ' + (git rev-parse --verify origin/main 2>$null))
    $exists = git cat-file -t $base 2>$null
    if ($exists -ne 'commit') { Write-Warning 'SHA BASE nao encontrado localmente; Opus devera verificar fetch sem descartar arquivos.' }
    $dirty = @(git status --porcelain)
    Write-Output ('Arquivos alterados/desconhecidos: ' + $dirty.Count)
    foreach ($i in $dirty | Select-Object -First 12) { Write-Output ('  ' + $i) }
    foreach ($d in @('C','F')) {
        $drive = Get-PSDrive -Name $d -ErrorAction SilentlyContinue
        if ($null -ne $drive -and $null -ne $drive.Free) { Write-Output ("Disco ${d}: livre {0:N2} GB" -f ($drive.Free / 1GB)) }
    }
    Write-Output 'FIM. Nada foi alterado. Opus deve revisar qualquer diferenca antes de editar.'
}
finally { Pop-Location }
