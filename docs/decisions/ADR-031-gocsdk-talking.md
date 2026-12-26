# ADR-031 · Corrigir o texto que derruba o daemon Bluetooth em chamada

Estado: **aceita para compilar a ROM 1.1; gravar na central ainda depende do Bruno** · 2026-12-25

**Contexto.** Um formato inválido no `gocsdk_xr829` derruba o Bluetooth quando um dado do OBD chega durante a chamada (`docs/research/BT_CHAMADA_OBD_20261225.md`). O app reduz a janela, mas não a fecha: o próprio daemon também envia dado ao conectar o OBD.

**Decisão proposta.** Levar para a próxima ROM a troca de 2 bytes de `rom/gocsdk_talking_patch.py`, sobre o dual-pass da ROM 1.0.0. Muda só o texto do log, sem código nem tamanho.

**Fora desta decisão.** O patch de `rom/gocsdk_hfp_patch.py` (saída do daemon com `hfstate=1`) é outra falha e não entra junto.

**Consequências.** Receita, guarda e aprovação da ROM precisam aceitar o hash novo. Exige compilar a ROM (WSL com 8 GB) e instalar por USB, com a ROM atual pronta para voltar. Nada disso foi feito. `hardware_field_proven=false`.

**Revisitar quando** o teste de chamadas com a vc120 mostrar se ainda há queda.

**Decisão de 25/12/2026.** O Bruno pediu a ROM nova antes da próxima visita e delegou as decisões técnicas a um auditor (Opus). O auditor decidiu incluir a troca só no perfil 1.1, sem esperar o teste de chamadas: o teste mede a proteção do app, e o defeito do daemon já está provado no binário e no tombstone. Os perfis 0.9 e 1.0 continuam aceitando só `13d84141…`; o 1.1 aceita só `7bed8b38…` (`rom/rom110_talking_approval.json`). A eficácia no carro não foi verificada.
