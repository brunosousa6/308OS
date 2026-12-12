# 12 — Gates de engenharia e condições objetivas de conclusão

Gate tem **estado** `PENDENTE`, `PASSOU_SOFTWARE`, `PASSOU_AVD`, `PASSOU_CAMPO`, `FALHOU` ou `BLOQUEADO_COM_JUSTIFICATIVA`. Não confundir níveis. Na release, usar `PASSOU_SOFTWARE` para aquilo que só passou em laboratório.

| Gate | Critério objetivo | Prova exigida | Bloqueio de release? |
|---|---|---|---|
| G00 — referência | Branch e SHA verificados e `git status` auditável | commits HEAD+diff | Sim |
| G01 — áudio base | `NativeAudioStateRepository` manual mantém resultado e backup original | JUnit atual verde | Sim |
| G02 — opt-in | toggle OFF default, perfil+confirmação exigidos | testes ON/OFF | Sim |
| G03 — boot seguro | estado NWD estável, ré/call conhecidos, uma tentativa/boot, sem concorrência | FakeCentral/reboot/O-08 | Sim |
| G04 — backup | `nwd_native_prev` preservado ao auto-restore; boot snapshot separado | bytes comparados no teste | Sim |
| G05 — áudio hardware | efeito audível e persistente após reboot com NWD | logs A/B usuário + medição se possível | Não para APK; **sim** para dizer 'áudio definitivo' |
| G06 — AA NAV | evento tipado/TTL/limpeza sem callback antigo | testes JVM AIDL/state | Sim |
| G07 — seta centro | seta sobre o carro, não tapa o carro nem altera segurança | AVD 1024x600 com probe | Sim |
| G08 — Waze | AA minimizado, áudio/notificação já possível, sem radar falso | testes AA, disclaimers | Sim para não inventar alerta |
| G09 — regressão | AA capa, split vc47, CAN/OBD/trips/ECO, FM/BT e ré não pioraram | CI e smoke | Sim |
| G10 — emulador | AVD janela clicável visível e demo | evidência AVD + status da sessão gráfica | Sim para UX, se ambiente suporta; bloqueador explicado se não |
| G11 — release | CI verde, apk SHA, assinatura e rollback | CI URL/build logs | Sim |
| G12 — integração ROM | modificações HAL/MCU/firmware necessárias e identificadas? | relatório independente | **Não** obrigatório para APK; risco de recuperação anterior não vira novo gate |

## Pontos de decisão obrigatórios

**D1: Som nativo mudou no ouvido e persistiu só em Settings?** Não chamar de hardware comprovado. Registrar `LEITURA_PUBLICADA`, `EFEITO_PENDENTE` e testes com usuário. Ajustar causa real.

**D2: A NWD reinicializa perfil 2 vezes após boot?** Não disparar tx6 cedo, esperar estado estável; se ainda reverter, não entrar em loop infinito. Abrir investigação do serviço nativo.

**D3: Waze radar:** sem evento explícito de câmera no protocolo/SDK, não mostrar alerta. Pode haver áudio de alerta Waze enviado pelo telefone, mas é responsabilidade do app móvel, não telemetria do 308OS.

**D4: O tipo de manobra AA não chega no Shell:** enriquecer callback AIDL aditivo com versão e testes; se caminho tipado alternativo existe, usar. O fallback textual nunca fabrica direção.

**D5: Falha interprocesso O-08:** comportamento fail-closed sem EQ writes. Registros de múltiplos processos não autorizam limpar agressivamente serviços da NWD.

**D6: ROM 0.9:** só estudo e relatório se camada Android não tiver caminho suportado; sem patch em kernel/áudio, sem flash.

## Lista das não regressões mais importantes

1. `AaSurfaceView` clip corrigido vc47, ao vivo e no dividido 75/25.
2. Sessão AA contínua na Home minimizada: áudio/mídia continuam sem `Surface`.
3. Ré e chamadas sempre têm prioridade maior que indicadores de navegação.
4. A fonte de áudio native não é silenciosamente alterada pelo auto-profile.
5. `nwd_native_prev` / perfil manual intactos mesmo com falha no boot.
6. Nenhuma gravação em banco de viagens por cenas simuladas da AVD.
7. Nenhum comando físico ao veículo e nenhuma instância OBD extra.
8. Fonte de radar somente de evento explícito real (ainda não verificado).
9. Vc47 permanece versão rollback para hardware.
