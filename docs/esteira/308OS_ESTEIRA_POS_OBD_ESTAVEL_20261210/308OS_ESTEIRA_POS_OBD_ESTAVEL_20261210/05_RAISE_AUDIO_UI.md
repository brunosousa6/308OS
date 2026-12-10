# Integrações NWD/RAISE, áudio e interface 1024×600

## C07 — Info Car / Trip A/B

A fotografia da aba `Computador original • Trip B` mostra `sem quadro Raise` nos três cards. `NwdTripStore` já aceita quadros `0x33/0x34/0x35` do log `com.nwd.can.setting` com validade monotônica, sessão e distinção restaurado/simulado. **Não é prova de ausência do sinal na caixa.** Pode ser que o OEM só solicite quadros ao abrir Info Car, ou que o 308 OS não receba o stream/permite logcat; hipótese a verificar com engenharia reversa e captura passiva.

1. Inventariar `com.nwd.can.setting`, `TripFragment`, `CanSettingController` e o caminho UART `/dev/ttyS4`; distinguir fonte `CarInfo` pública de `TripInfo` interno.
2. A partir das capturas reais existentes (sem inventar), validar parser/checksum/unidades/estados de `0x33`, `0x34`, `0x35`; criar replay com casos de frame corrompido, duplicado, buffer antigo, reset e ausência prolongada.
3. Usar `RaiseObservation` com logs disponíveis sem duplicar leitor, abrir UART em paralelo, acionar `0x8F`, ou elevar `canapp_debug` em produção sem autorização. Medir origem, timestamp e taxa por quadro.
4. Tela experimental deve mostrar `NÃO RECEBIDO`, `RESTAURADO/ VENCIDO`, `PROVÁVEL`, `VALIDADO` e qualidade por sinal. **Nunca** promover Trip A/B estimado como dado original, e não tratar ausência como valor zero.
5. Quando existir prova offline e log real, integrar com `VehicleBridge` de observação. Medição de campo futura apenas por canal passivo/supervisionado. `com.nwd.can.setting` está em partição `carconfig` assinada pela NWD: `system.img` sozinho não substitui seu código.

## C08 — Config Info Car (perfil CAN)

Implementar **espelho somente leitura** do perfil (marca/modelo/variante CAN se acessíveis), com export de snapshot saneado. Registrar chave, origem, tipo, confidence e caminho de acesso. **Não** oferecer mudança de protocolo: isso pode afetar ré, luzes, volante, portas. `CanProfile.java` pode ser implementação real do espelho, com teste, em vez de classe vazia criada só para ficar verde no CI. Se dados NWD não forem acessíveis sem novos privilégios, entregar estado `NÃO SUPORTADO` real.

## C09 — Som, rádio, telefone e volante

`docs/research/NWD_AUDIO_KEYS_CONTRACT.md` é a referência principal do firmware exato:

- NWD publica `mcu_system_volume`, `mcu_mute_state`, `mcu_current_source`, `mcu_backcar_state`, `key_bt_state`, `bt_phone_status`, `mcu_state` em `Settings.System`; leitura serve para nova UI. Nem sempre reflete ganho físico real na ré/chamada.
- `ACTION_REQUEST_SET_SYSTEM_VOLUME` (`extra_volume`, 0–40) e `ACTION_SET_MUTE` (`extra_mute`) são escritas que podem atingir MCU e hardware; NÃO habilitar por conta própria.
- Broadcast `ACTION_KEY_VALUE`: `extra_key_type` é a origem (0 painel,1 controle remoto,2 volante), não down/up. `extra_key_value` ausente default 0 = POWER; nunca emitir teclas artificiais sem ADR.
- `isArmDsp=false` não significa que EQ OEM/PT2313 inexista. A imagem da aba Hardware é só prova de UI; sem medir não afirmar que sliders controlaram chip.
- Prioridades imutáveis: ré > chamada > navegação > mídia; volume e mudo OEM são autoridade principal até homologação.

Trabalho offline: melhorar estados de fonte e implementação Binder existente, mapear ação do telefone, KEY_EVENT, Playback/SourceMgr, sonorização com A/B bit-exato sem DSP duplo; testes de comandos repetidos e ausentes. Testes físicos futuros com volume inicial baixo, carro estacionado, chamada sem dirigir; nenhum comando MCU/I²C durante a esteira.

## C10 — Interface observada

1. Melhorar contraste de notas sob os cartões (`vencido`, `Estimado`, `sem fonte`, `não suportado`), sem ocultar qualidade. Fotos têm brilho e moiré, então usar screenshots nativos via AVD e medição na tela real para decidir alterações.
2. Telas Início e Viagens: diferenciar `cobertura de dados` de `confiabilidade estimativa`; custo sempre com `~` e fonte do preço. Não permitir 'idade 499126h'.
3. Tela OBD: agrupar suportados ao vivo, não suportados pela ECU, não consultados e dados vencidos; mostrar N/M respostas válidas, janela e protocolo. Não sobrecarregar CPU GPU Mali-400 com redraw full a 1Hz se texto igual.
4. Trip A/B: manter `sem quadro Raise` visível, com botão de diagnóstico somente leitura; não converter dados brutos sem unidade.
5. Mapa: quando `.map` ausente, exibir instrução clara; instalar por mídia no armazenamento adequado e verificar hash/licença, não embutir mapa de centenas de MB automaticamente no `system.img` de 2GiB.
6. Layout 1024×600/160dpi: mínimo toque 48dp, contraste >=4,5:1 para texto comum em captura digital, sem truncamento, emulador API25 e tela física para validação final. Testar modo dia/noite.

## Critérios de aceite

- Nenhum serviço NWD essencial removido ou duplicado.
- Nenhum quadro CAN transmitido por novo código.
- Rádio/AA/BT/telefone/ré preservados em simulações, com testes físicos pendentes explicitados.
- Zero dados simulados, estimados ou restaurados rotulados como medições originais ao vivo.
