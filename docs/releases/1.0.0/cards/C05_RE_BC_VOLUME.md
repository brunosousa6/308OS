REGRAS FIXAS (todo cartão):
- Repositório C:\308OS. Responda e comente em pt-BR.
- Altere SOMENTE os arquivos listados em "Arquivos". Não crie outros, salvo os listados.
- Proibido: git add/commit/push, adb, gradle, rede, apagar arquivos não listados, mudar constantes de hash.
- Android: Java 8, API 25, sem libs novas. Testes JVM em android/app/src/test/java (JUnit 4).
- Não invente protocolos NWD/MCU/CAN. Simulado nunca é real.
- Ao fim, responda só: arquivos alterados, o que fez (5 linhas), pendências.

CARTÃO C05 — Pesquisa (somente leitura): botão do computador de bordo + caminhos reais de volume
Não altere código. Só crie o relatório.
Fontes: logcats em diagnostics/ (campo_*, logcat_*.txt, session_*), APKs/decompilados NWD já extraídos (procure com 'git ls-files' e em diagnostics/*/apks, firmware/extracted/*/system/app), código android/app/src/main/java/br/os308/shell/keys/*, android/app/src/main/java/br/os308/shell/media/*, android/app/src/main/java/br/os308/shell/audio/*, android/app/src/main/java/br/os308/shell/screens/audio/*, android/aaengine/src (location/SpeedVolume*.kt, input/*).
Perguntas:
A) Que evento o botão físico do computador de bordo (haste do limpador / botão "trip") gera na central: key code / broadcast NWD / quadro CAN? Qual componente NWD abre a tela nativa (activity/intent) e por quê o 308OS perde o foco? Cite arquivo:linha ou trecho de log. Proponha como manter o 308OS na tela atual SEM quebrar o computador de bordo original (ex.: consumir o broadcast, intent-filter de maior prioridade, reabrir a Home), dizendo o que é comprovado vs hipótese.
B) Liste cada caminho de controle de volume COMPROVADO que o código atual já usa ou que existe na NWD: AudioManager (quais streams), comandos de áudio NWD que o 308 Audio já envia (classe:método), aaengine (SpeedVolume), player local (AudioTrackSink). Para rádio FM nativo e Bluetooth A2DP nativo: existe comando de volume documentado? Se não, qual o impedimento exato.
C) Existe evento de tecla solta (key up) ou repetição ao segurar nos broadcasts NWD do volante? Evidência.
Saída: docs/research/RE_WHEEL_BC_VOLUME_PATHS_20261216.md, cada item com classificação confirmado/provável/não verificado e evidência.
Arquivos: docs/research/RE_WHEEL_BC_VOLUME_PATHS_20261216.md
