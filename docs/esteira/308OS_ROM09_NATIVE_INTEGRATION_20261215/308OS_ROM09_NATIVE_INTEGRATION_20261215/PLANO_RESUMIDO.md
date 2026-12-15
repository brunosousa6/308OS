# ROM 0.9 — Decisao de produto e rota de engenharia

**Decisao:** implementar uma ROM 0.9 em Android 7.1 para Allwinner T3/K2001N, partindo da ROM 0.8 e do firmware NWD original, com interfaces 308OS de audio e conexoes e patch proprietario Bluetooth apenas depois de uma prova reprodutivel. A ROM e uma fase de independencia gradual, nao a substituicao de toda a plataforma.

**Bluetooth:** o evento SPP do telefone abre instancia 1, a GOC injeta `ATST19` e a instancia 0 do OBD deixa de ter socket local, embora o link permaneça marcado conectado. O rebooot da central resolveu; a falha e da pilha NWD provavelmente. Corrigir no daemon ao limitar sondagem e nao cruzar sockets, mas primeiro desmontar, reproduzir em harness e comprovar offsets e hash do arquivo exato. Nao usar `BTFeature.SppDisConnect` por indice incerto.

**Som:** o hardware da familia PT2313 tem loudness, bass/treble, balance/fader; nao possui EQ 32-band de verdade. O 308 Audio controla recursos nativos por contratos NWD e DSP digital por rota para AA/player, incluindo BassBoost e limiter. Manter `com.nwd.audioset` como fallback ate retirar sua dependencia de UI, sem apagar `com.nwd.setting.service`.

**Conexoes:** painel 1024x600 com telefone HFP, musica BT A2DP, OBD SPP + dados, Android Auto USB, estados separados e diagnostico da GOC. Pareamento real permanece OEM ate um mecanismo proprio comprovado.

**Independencia:** Home, experiencia, estados, menus, media e diagnosticos tornam-se nossos; NWD permanece como backend isolado de MCU, radio, camera e telefonia quando necessario. Pilha Fluoride XR829 e kernel moderno ficam em laboratorio; nao entram nesta ROM.

**ROM builder:** gerador 0.8 admite operacoes restritas; nova operacao allowlisted para substituir somente um binario exato, hash de origem/saida, ARM32, metadados, e2fsck, controle negativo, diff e rollback. Receitas lab, compat (nao anuncia BT fix) e native (somente com patch provado).

**Gates:** CI verde, patch reproduzivel, UI no AVD, nao perder AA/OBD/FM/HFP/re, 5 boots audio, 20 reconexoes telefone com OBD continuo, recuperacao sem Android provada, 2 backups, 2 midias, autorizacao do usuario antes do flash. Sem prova, entregar laboratorio, nao instalar.

**Primeiro comando para Claude Opus:** seguir `09_PROMPT_MESTRE_CLAUDE.md`; trabalhar com no maximo dois agentes Sonnet/Haiku simultaneos, commits pequenos, sem decidir novos requisitos, sem flashear o veiculo.
