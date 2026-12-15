# Sequencia pratica de campo da ROM 1.0.0

Sessao 0: carro parado, motor com energia estavel, ADB somente rede controlada. Registrar foto de versao/ROM, backup do historico, perfil de audio, pareamento telefone e OBD, fonte, estado trip A/B. Blackbox ON. Testar pacote NAO GRAVA/verify, depois gravar RC 1.0.0 experimental autorizado.

Sessao 1: boot, tela inicial, re, volume, mudo, bluetooth parear/reconectar, HFP chamada teste supervisionada, A2DP musica e FM. Verificar que gocsdk patchado no `/system`, que servico subiu, e Blackbox marcou `BOOT_FINISHED`.

Sessao 2: OBD lendo 1Hz+; telefone liga/desliga BT, chamada, A2DP, SPP telefone: 20 ciclos; registrar perda e recuperacao. AA USB em rota Waze minimizada, comandos volante simples e duplos com outro operador anotando; motorista nao digita.

Sessao 3: audio 5 boots, `Meu Som` restore e loudness, fader/balance, FM/BT/AA/player, perfil A/B. Sem mudanças durante re/chamada. Smart Audio velocidades com motorista assistido ou simulacao; calibracao real em janela Trip A >=5 km e boa cobertura.

Sessao 4: curiosidades CAN apenas com parado: reset fisico Trip A, Trip B nao muda, captura CAN; testar TX de reset somente se bytes de comando comprovados, risco local e operador; relogio visor superior primeiro teste observacional, depois TX controlado se comprovado. Voltagem contra multimetro, se houver fonte valida.

Sessao 5: 60min uso continuo com OBD/AA alternando, medir CPU, RSS, ANR, bloqueios, lags e queda de frames, export Blackbox e revisar. Nao confundir estabilidade com 'nenhuma falha' se dados do log nao foram capturados.
