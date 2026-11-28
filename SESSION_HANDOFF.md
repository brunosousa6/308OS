# SESSION_HANDOFF

**Sessão:** 2026-11-28 (Opus 5.5, arquiteto) · **Fase:** 1B; o usuário vai à central em seguida.

## Decisão do usuário (2026-11-28)
O 308 OS vira a tela inicial (H5), com os serviços da NWD por baixo. Trazer para dentro o que for nosso. Rádio, Android Auto e câmera de ré ficam nos apps NWD/HUR, com retorno ao HOME. ROM própria só com recuperação FEL/SD testada. ADR-007 aceito.

## Concluído (commits locais)
| Commit | Entrega |
|---|---|
| afead11 | destaque do botão de fonte em Ajustes (`Ui.setPrimary`) |
| cadcc34 | ré, iluminação e aviso de porta por broadcast; ids eval `br.os308.shell.eval` / launcher `br.os308.shell`; roteiro H5 |
| 75ca5af | NWD_REVERSE_ENGINEERING §12 (BT, rádio, portas, câmera) |
| e43d2ee | ADR-007 |
| 496273f | MediaHub: fonte "NWD (somente exibição)" |
| fb0b4a4 | portas por abertura (DoorCallBack tx 11/12); `vehicle_api.json`; `10_observe_nwd` + 7 chaves; NEXT_CONNECTION §7 |
| (este) | correções da revisão: texto sem capô, uid recusado, varredura somente-leitura, sessão por bind, `onLinkLost`, mídia sem tecla |

## Testes (último resultado)
JVM 240/240 · Python 194 OK (2 pulados) · PowerShell 171/171 · lint e os dois APKs OK (eval `4e79c9d68704…`, launcher `61a8a2915ee9…`).

## Próxima ação
1. **Na central:** seguir NEXT_CONNECTION, "Visita de 2026-11-28" e §7. Instalar o eval novo só com confirmação do usuário (escreve na central); o H5 (§6) só com autorização na hora.
2. Ao voltar: registrar os resultados do §7 no STATUS e promover "provável" a "confirmado" onde a validação mostrar.
3. Depois: modo aprender do volante; player local; OBD ELM327 quando houver o adaptador.

## Bloqueios
Nenhum no PC. O APK eval antigo (`br.os308.shell`) continua instalado na central; o launcher, ao ser instalado, substitui esse APK.
