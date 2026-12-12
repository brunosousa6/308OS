# Relatório final da vc48 (0.14.6-alpha)

Data: 2026-12-12. Nada foi instalado na central. Níveis de prova: `PASSOU_SOFTWARE` (testes), `PASSOU_AVD` (emulador, dados SIMULADOS), `PASSOU_CAMPO` (central real). **Nenhum item desta versão tem `PASSOU_CAMPO`.**

## Baseline
- HEAD inicial: `0d70d5f` (vc47), CI 48878420671 verde. Código final: `0efd799`.
- Branch: `feat/vc48-native-audio-boot-mini-navigation`. `main` não foi alterada.
- Launcher: `backups/apk/48_launcher_274016dcc319.apk`, SHA-256 `274016dcc319afec61fe6424824be792d42e576d4210bd7c6b1396efe7f76f27`
- Eval: `backups/apk/48_eval_cb0663f79adb.apk`, SHA-256 `cb0663f79adb9fc7d0c02bbe628ab0d885cc80a39a6f788cec520836bf921489`
- Rollback: `backups/apk/47_launcher_6be302185217.apk`
- CI: ver `STATUS.md`, entrada da vc48.

## Entregas
| Tarefa | Commit | Testes | Resultado | Restrições |
|---|---|---|---|---|
| Restauração do som ao ligar, opt-in | `fa09664`, `0efd799` | `NativeAudioBootRestoreTest` + reinício no AVD | PASSOU_SOFTWARE, PASSOU_AVD | serviço da NWD simulado; efeito sonoro não verificado |
| Capturar e confirmar o perfil | `fa09664` | JVM + toques no AVD | PASSOU_SOFTWARE, PASSOU_AVD | nenhum ajuste é enviado ao confirmar |
| Navegação tipada do Android Auto | `4bd19e6` | 20 testes novos | PASSOU_SOFTWARE | sem sessão real observada |
| Seta acima do carro | `a429325`, `0efd799` | NAV-LEFT, ROUNDABOUT, LONGROAD, UNKNOWN | PASSOU_AVD | cenários SIMULADOS |
| Waze e limites | `a429325`, `4eab03f` | captura da tela | PASSOU_AVD | sem radar: o protocolo não traz o evento |
| AVD clicável | — | janela aberta na porta 5554 | PASSOU_AVD | `avd_clickable.ps1` falhou na porta 5676 (abaixo) |

## Áudio após reinício
- **Causa:** sem `audio_param_memory` no `UartConfig.ini`, a NWD volta a preset 1, fader e balanço 7 e loudness 0 a cada partida do serviço. Confirmado no código e no arquivo coletado da central; efeito em campo não medido. Detalhes em `docs/field/AUDIO_BOOT_PERSISTENCE_VC48.md`.
- **Espera:** mínimo de 15 s ligado, serviço de som da NWD de pé, três leituras iguais, ré e chamada confirmadas como inativas. Janela de 90 s, uma tentativa por inicialização.
- **Envio:** só tx 6. No AVD: aplicado e publicado uma vez; preset foi de 1 para 0.
- **Backup:** `nwd_native_prev` não é tocado pela restauração (teste compara o conteúdo); o som anterior vai para `nwd_native_boot_before`.
- **Som físico, FM, Bluetooth e AA:** pendentes de campo.
- **ROM/HAL:** necessidade não comprovada.

## Defeitos achados no emulador e corrigidos
1. Faixa de orientação branca com texto branco. Há teste de contraste em todos os temas.
2. Nota do Waze espremia o último botão e cortava a linha de estado do Android Auto.
3. `mcu_state=1` sobrevive ao reinício. A janela aplicava com o serviço da NWD parado e gastava a única tentativa. Agora as leituras só contam com o serviço de pé.

## Testes
- App JVM: 2185 eval e 2185 launcher, 0 falhas. `aaengine` 105 e `audiodsp` 30, 0 falhas (rodados antes do último ajuste, que não tocou nesses módulos).
- Lint: eval e launcher no commit final; `aaengine` antes do último ajuste. Sem erros.
- Python: 922, 4 ignorados. PowerShell: 269.
- AVD: 32 telas padrão sem falha, rodadas antes dos ajustes da tela Navegação e do serviço da NWD; essas duas partes foram conferidas de novo à parte.
- AA real, divisão 75/25 com vídeo, OBD, CAN, viagens, ré e chamadas: cobertos só por testes JVM, não exercitados com hardware.

## Gates
| Gate | Estado | Evidência / pendência |
|---|---|---|
| G00 | PASSOU | `BASELINE_CHECADO.md` |
| G01 | PASSOU_SOFTWARE | `NativeAudioStateRepositoryTest` |
| G02 | PASSOU_SOFTWARE, PASSOU_AVD | desligado por padrão; ligar exige perfil, confirmação e referência |
| G03 | PASSOU_SOFTWARE, PASSOU_AVD | mesmo boot recusado; novo boot aplica uma vez |
| G04 | PASSOU_SOFTWARE | testes A* do backup |
| G05 | **PENDENTE DE CAMPO** | ouvir antes e depois do reinício |
| G06 | PASSOU_SOFTWARE | sessão AA real pendente |
| G07 | PASSOU_AVD | 1024×600, faixa acima do carro |
| G08 | PASSOU_SOFTWARE | alerta sonoro com AA minimizado pendente de campo |
| G09 | PASSOU_SOFTWARE | smoke em hardware pendente |
| G10 | PASSOU_AVD | janela aberta na porta 5554 |
| G11 | PASSOU | CI 49034833866 verde; APKs, assinatura e rollback conferidos |
| G12 | NÃO NECESSÁRIO | proposta separada: `audio_param_memory` |

## Instalação e retorno
- Só com autorização e carro parado: `docs/RUNBOOK_CENTRAL.md` e `scripts/14_deploy_apk.ps1`. Assinatura igual à da vc47; só ARMv7.
- Voltar: `14_deploy_apk.ps1` com o APK 47 e `-Rollback`, que preserva os dados.
- **Nunca** instalar na central o APK compilado com `-Pemu`.
- Riscos: O-08 (dois processos após instalar; confira antes de testar o som) e grave pesado possivelmente não reenviado pela NWD (A-H2).

## Pendência de ferramenta
`avd_clickable.ps1` usa a porta 5676. O `adb` só procura emuladores até a 5585 quando o servidor sobe depois deles, e o script esgota os 300 s. Contorno: abrir com `-Port 5554`.

## O que depende do usuário
1. Autorizar a instalação da vc48.
2. Teste do som com reinício, pelo roteiro de `AUDIO_BOOT_PERSISTENCE_VC48.md`.
3. Uma rota real no Waze com o AA minimizado.
4. Aprovar o visual da seta e a junção em `main`.
