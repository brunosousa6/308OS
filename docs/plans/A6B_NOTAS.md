# A6b - notas

- NativeSettings: CLOCK = "Hora da central (Android)"; HEADUNIT/DISPLAY_SETTINGS com note "Tela do Android: não é o painel NWD"; `Target.isAndroidFallback()`.
- keys/KeyEventExport (novo, puro): JSONL; cabeçalho com `provenance` (FIELD/SYNTHETIC/REPLAY/UNKNOWN) e `simulated=false` só com FIELD explícito (padrão UNKNOWN => true); `overwritten = total - retained - rateDropped`; `seqGaps`; extras tipados parseados do resumo existente (item malformado => type "?"); `nativeEffect` separado, só FIELD e seqRef existente. Não ligado a UI/arquivo (sem alterar Receiver/Prefs/MainActivity).
- PoC trio: `src/test/java/br/os308/shell/lab/` (6 arquivos, nenhuma em src/main). Extensões ao §7.3: resultados `REFUSED_ACC_OFF` e `TRANSPORT_FAILED`. Backoff: falha 1 => 10 s, 2 => 30 s, 3 => DISABLED (o 60 s só existe em `backoffMsFor(3)`, nunca é aguardado). Timeout lazy (sem agendador): avaliado em state()/requestTrio/onFrame.
- Orçamento reservado 3 vagas e não devolvido; um controlador novo compartilhando o orçamento é recusado (REFUSED_BUDGET).
