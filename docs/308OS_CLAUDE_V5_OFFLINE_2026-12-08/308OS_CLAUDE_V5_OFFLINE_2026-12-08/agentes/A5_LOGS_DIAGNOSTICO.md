# A5 — log-analyzer (Haiku LOW) -> android-developer (Sonnet MEDIUM)

**Objetivo:** analisar offline problemas de campo já registrados: `run-as corrupt installation`, relaunch `br.os308.shell-2` vs `-1`, OBD vc27 reprovado, AA/vídeo/áudio, CAN/trip 92,1 vs 68 km.

**Primeira fase READ-ONLY:** ler trechos estritamente relevantes de `docs/plans/v4/RELATORIO_FINAL.md`, `V4-08_CAN_VIAGEM.md`, `V4-09_AA_OBD_EQ.md` e logs locais SE EXISTIREM em `diagnostics/`. Não inventar conexão física ou dados atuais.

**Segunda fase (somente com bug reproduzido):** criar fixture/teste offline e propor mudança pequena em arquivos explicitamente liberados pelo M0, sem conflito com A3. Testar backoff/cancelamento/RFCOMM e relaunch sem alterar pacotes reais.

**Aceite:** fato / hipótese / teste / resultado / campo pendente claramente rotulados. Nenhuma declaração de que OBD/AA vc31 funcionou no carro. Sem ADB físico, commits ou push.
