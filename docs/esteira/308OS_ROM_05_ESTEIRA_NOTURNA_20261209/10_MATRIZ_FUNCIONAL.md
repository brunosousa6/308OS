# 10 — Matriz de funcionalidades da ROM 0.5 e seus limites

A ROM é classificada por **capacidade demonstrada**, não por número de linhas de código. Cada item abaixo deve receber `OFFLINE_TESTED | AVD_TESTED | FIELD_TESTED | NOT_SUPPORTED | BLOCKED` e link para teste real. `NOT_SUPPORTED` é aceito quando uma API OEM não existe, mas nunca escondido como sucesso.

| Função | Meta para ROM 0.5 | Prova offline exigida | Prova física futura |
|---|---|---|---|
| Inicialização do 308 OS | HOME da 0.5, serviços próprios com flag | AVD API25/boot receiver, sem ANR | boot frio e ACC |
| Diagnóstico Bluetooth | distinguir GOC, RFCOMM, ELM, ECU | mocks de cada falha e diag visível | logs da GOC |
| Pareamento OBD | tela de descoberta/estado e preparação | contrato real OEM via JADX | conectar adaptador novo |
| OBD automático | dono único fail-closed, reconexão segura | dois processos, kill, HFP/ACC, timeout | 3 conexões reais, métricas comparáveis |
| CAN dados de veículo | preservar `NwdVehicleProvider` | regressão read-only | CAN×OBD comparação |
| Info Car/Trip A/B | dados do OEM em observação, frescor, unidade | replay 0x33/34/35 e TTL | tela Info Car e logs pareados |
| Config Info Car | mostrar perfil CAN real se acessível sem escrita | APK/INI/Binder map e teste read-only | comparar com tela OEM |
| Rádio | sintonia e estado com guard e confirmação | Binder fake e teste de estado | FM real, estações |
| Música Bluetooth | fonte e play/pause via GOC/NWD | A2DP mock, transições e mute | áudio real e chamadas |
| Telefone | estado/ligação pelas APIs NWD existentes | guard de HFP e privacidade | ligação supervisionada |
| Som, volume | mostrar e comandar apenas canais NWD comprovados | snapshot/restore e comparação protocolos | knob físico e ouvido |
| Equalizador | DSP do AA preservado; PT2313 por OEM, condicional | DSP de software, EQ guard | A/B físico com referência |
| Volante | diagnosticar ações sem duplicar | listener e mapa offline | teclas do volante reais |
| Ré e câmera | OEM preservado e com prioridade | compat/guards | teste de ré parado |
| Android Auto | pipeline e áudio sem regressão | AVD mocks e testes aaengine | navegação, som, telefone |
| Segurança ROM | only `/system` diff, OTA test/write/restauração | hashes por arquivo, e2fsck, ZIP + signatures | recovery independente, rollback real |

**Regra para “tomar controle”:** o 308 OS deve ser a **interface e coordenador**. Serviços de hardware OEM permanecem até haver prova concreta de substituição. Controle de múltiplas fontes = usar um único protocolo centralizado com confirmação de readback e sem competir com processos NWD.
