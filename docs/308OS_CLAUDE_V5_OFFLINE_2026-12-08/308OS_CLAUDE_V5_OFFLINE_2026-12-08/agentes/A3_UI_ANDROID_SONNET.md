# A3 — android-developer | Sonnet LOW -> MEDIUM

**Objetivo:** resolver quatro defeitos da vc31 Eval documentados após teste físico: (1) mistura de fontes reais e simuladas na Home (P0), (2) Rápidas com comandos globais Wi-Fi/BT/brilho/volume no Eval (P0), (3) moldura vazia em Aparência (P1), (4) popup Opções com barras do Android sobrepostas (P1).

**Propriedade:** classes de interface em `android/app/src/main/java/br/os308/shell/screens/`, `widget/`, e respectivos testes; localizar via `rg`/Graphify, sem vasculhar projeto inteiro. Não mudar banco/SIGSTOP nem guardas.

**Teste:** JVM dirigido + AVD API25/1024x600 para cenários afetados; impedir alteração global no Eval mesmo se pressionar botão; rotular fonte e qualidade em cada valor.

**Aceite:** cada defeito com reprodução ANTES/depois e captura, sem regressão tema, abas ou Launcher. Nenhuma afirmação sobre AA/OBD físico. Retorno curto, sem commit/push/ADB físico.
