# ENTREGA_VC109 — 1.1.0-onda2, NORMAL e TESTE (21/12/2026)

## APKs (fora do Git, `backups/apk/`, SHA-256 em `109_SHA256SUMS.txt`)

| Tipo | Arquivo | SHA-256 | versionName |
|---|---|---|---|
| NORMAL | `109_launcher_76cfa6e00de7.apk` | `76cfa6e00de7b49e96f72ca40a928233ec89d884b9de49dcab43061a512b3994` | `1.1.0-onda2` |
| TESTE | `109_launcher_TESTE_63955b4e81d7.apk` | `63955b4e81d727118ed99f72fb4297e6b39b96e85b7a960c4c8753529d9dfaf9` | `1.1.0-onda2-teste` |

- Mesmo versionCode (109) e mesma assinatura da vc108 (certificado `7b38b249…b681`, conferido com `apksigner`). O NORMAL instala por cima da vc108 TESTE com `adb install -r`, sem perder dados. NORMAL e TESTE trocam entre si do mesmo jeito.
- **Instalado na central em 21/12, 18:2x, com o carro andando (autorizado pelo dono):** vc109 TESTE, pelo `scripts/14_deploy_apk.ps1` (108 → 109, exit 0). Backups: `diagnostics/drive_20261221_1808/app_inicio.tar` e `app_pre_vc109.tar` (md5 central = PC).
- Testes: JVM completa (`testEvalDebugUnitTest`) exit 0.

## O que mudou desde a vc108

| Item | Commit | Onde ver | Estado |
|---|---|---|---|
| Preço do combustível: abastecimento novo substitui o preço digitado; botão "Usar o preço do último abastecimento" | 560a8b8 | Ajustes › Viagens | falta usar no carro |
| Corrigir o custo das viagens desde o abastecimento, com cópia do banco e desfazer | 36b9eda | Ajustes › Viagens | falta usar no carro |
| Aviso de conta que não fecha e marca de tanque cheio (13/12 = parcial) | 6a0e335 | Ajustes › Viagens | falta usar no carro |
| Combustível no lançamento (Gasolina / Etanol / Meio a meio) | f6f779d | Ajustes › Viagens (formulário) e "Você abasteceu?" | não visto em tela |
| F18: abas Início, Carro, Mídia e Apps ficam montadas | aeefe8e | troca de abas | aceite só no carro (p99 ≤ 32 ms) |
| Tela Carro: mostrador não reinicia a animação a cada leitura | 4efce4b | aba Carro | remedir no carro |
| C41: ACC mantido pelo último evento da caixa CAN | 4ef9555 | Carro › Caixa CAN, botão da Trip | testar parado, motor ligado |
| Início: "Portas: sem dados" cabe | 954ee7b | Início | visto na central [C] |
| BSI: tabela com n contador (C37) | 127d777 | só código; sem cabo, nada é enviado | depende do log do C37 |

## Ordem no carro, parado, depois de instalar

1. Ajustes › Viagens: "Corrigir o custo de N viagens…" (2 toques).
2. Depois: "Usar o preço do último abastecimento".
3. Tocar no lançamento "13/12 · 20,0 L" e marcar como parcial.
4. Carro › Caixa CAN: botão "Atualizar Trip e autonomia" (2 toques). Anotar o texto e fotografar o painel.

## Voltar

- Para a vc108 TESTE: versionCode menor não instala por cima. Use `adb uninstall br.os308.shell`, que volta ao APK do /system e **pode perder os dados**. Depois instale `108_launcher_TESTE_fae59c6249e1.apk` pelo script 14 e restaure o `app_pre_vc109.tar` só se o dono quiser.
- Para desligar uma função nova: no NORMAL, as chaves novas vêm desligadas.
