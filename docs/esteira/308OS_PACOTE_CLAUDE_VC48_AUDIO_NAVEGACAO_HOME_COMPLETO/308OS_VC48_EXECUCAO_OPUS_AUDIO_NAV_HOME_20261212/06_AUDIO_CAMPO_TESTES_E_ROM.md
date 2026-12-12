# 06 — Áudio: passo a passo em campo, driver/HAL e ROM 0.9

## A. Teste executável no carro parado

**Nenhuma escrita automática sem consentimento.** Preparar backup de perfil em disco privado e evidências read-only. Não tocar em CAN, câmera de ré ou volumes críticos.

1. Confirmar que só um processo `br.os308.shell` está ativo (`O-08` do STATUS).
2. Confirmar app vc47 ou vc48 com mesmo assinante; ROM 0.8 intacta.
3. Em fonte FM, anotar preset/tons/fader/balanço/loudness no NWD e gravar snapshot só leitura.
4. Ajustar o som no app NWD até o usuário aprovar. Não forçar perfil de 31 bandas.
5. Em Som 308OS, `Capturar o som atual`; conferir os valores publicados; salvar hash.
6. O usuário confirma por audição (`Ouvi e confirmei este perfil`); auto-restore permanece OFF.
7. Simular perda de ajustes manualmente com o NWD e tocar `Aplicar meu som`; confirmar o som, valor e ausência de alterações de volume. Se o som não mudar, parar: testar H2 antes do boot.
8. Com auto-restore ainda OFF, fazer reboot normal autorizado e colher snapshots de áudio. Demonstrar exatamente o reset.
9. Ativar toggle auto-restore e fazer 1 reboot supervisionado; verificar logs de porta, hash, uma tentativa e leitura após 1,5s, e revalidação posterior.
10. Desativar toggle, reboot e comprovar 0 tx6. Restaurar perfil manual com botão, se necessário.
11. Repetir com AA e BT; na presença de chamada/ré a política deve bloquear, sem mudar áudio.

## B. Quando a alteração da ROM faz sentido

Não gerar nova ROM para a seta de navegação. Só planejar ROM 0.9 se ficar demonstrado que:

- o serviço NWD morre/reinicia em fase onde o APK não consegue recuperar adequadamente;
- o comando NWD suporta controle necessário mas exige permissão de sistema não disponível no launcher;
- o hardware exige correção efetiva na HAL/serviço de sistema, reproduzida em bancada;
- há necessidade real de integrar um serviço privilegiado com backup/rollback.

**Não fazer root hack `init.rc`, script de boot escrevendo Settings, patch binário de HAL ou transação Binder não autorizada como atalho**. 

## C. Matriz de origem e rota de áudio

Reabrir `docs/research/AUDIO_NATIVE_PATH.md` no HEAD e montar evidência atualizada por fonte:

| Fonte | Áudio pelo AudioFlinger? | HAL T3 | EQ nativo NWD/PT2313? | DSP software 308OS? | Prova no carro |
|---|---|---|---|---|---|
| FM | provável rota especial | provável | provável | não controla nativamente | pendente |
| Bluetooth A2DP | provável | provável | provável | não controla globalmente | pendente |
| Android Auto | sim, com áudio no `:aa` | T3 | provável | pode ter DSP próprio antes do nativo | pendente |
| Player local | AudioTrack/MediaPlayer | T3 | provável | pode ter DSP próprio | pendente |
| Chamada HFP | rota própria | provável | incerto | não alterar | pendente |

Ler os materiais NWD decompilados e o `audio.primary.t3.so` **apenas em cópias offline**; classificar strings de binário como inferência, não prova de write real. Procurar reinit de EQ no NWD service e o comando de aplicação depois de start.

## D. O que NÃO fazer nesta frente

- Não trocar HAL de hardware em ROM usada diariamente.
- Não mandar comandos diretos a PT2313 por I²C sem esquema validado e bancada.
- Não aplicar tx31 no perfil de 31 pontos nem converter dB de referência para faixas inteiras de NWD por fórmula não provada.
- Não enviar `setGainParam`, mudo/volume, troca de fonte, nem bypass do próprio Android Auto para corrigir EQ.
- Não alterar os filtros físicos do Taramps por software. O TS400x4 tem configuração física; os controles não estão na central Android.

## E. Evidências para decidir ROM 0.9

Criar `docs/field/AUDIO_BOOT_PERSISTENCE_VC48.md` com:

- E1 pré-boot, E2 NWD inicializando, E3 NWD pronta, E4 pós-restore, E5 1min depois;
- Settings snapshots (com carimbo de tempo);
- lista exata de tx6 aceitos/publicados;
- confirmação audível por fonte;
- se reset acontece antes/depois do launcher;
- classificação 'APK suficiente' OU 'ROM necessária' com evidência.

Se o APK resolve, **não gerar ROM 0.9**. Caso ROM necessária: abrir uma esteira separada de bancada, não executar neste pacote.
