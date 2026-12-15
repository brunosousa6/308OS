# Testes negativos obrigatorios 1.0.0

## Firmware
NF01 SHA original errado -> patcher recusa. NF02 old bytes em outro offset -> recusa. NF03 arquivo ELF nao ARM32 -> recusa. NF04 diff fora janela -> recusa. NF05 manifesto falsificado -> recusa. NF06 `LAB` renomeado `NATIVE` -> recusa. NF07 replacement segundo arquivo -> recusa. NF08 `boot.img` modificado -> recusa. NF09 path em `/dev` ou symlink -> recusa. NF10 imagem incompleta -> recusa. NF11 OTA pacote de retorno aponta candidata -> recusa. NF12 ZIP USB alterado apos copiar -> recusa.

## Wheel
NW01 1 tecla fisica por duas rotas -> 1 acao. NW02 duas teclas fisicas 180ms -> 2 acoes. NW03 outra origem com mesmo gesto/downTime -> 1 acao. NW04 troca AA->FM -> dona muda, sem pular duas. NW05 chamada no momento da tecla -> nao rouba chamada. NW06 mudo/volume -> NWD. NW07 keycode ausente -> nunca POWER. NW08 nwd type byte2 com valor5 -> next, type0 -> log somente. NW09 long sem flag -> nao inventar. NW10 2 cliques com 80ms: se NWD engole o segundo, log mostra ausencia e nao afirma 'corrigido'.

## Audio
NA01 preset 1->0->UNDO restaura 1 e loud. NA02 loudness alterna e UNDO volta. NA03 teste salvamento interrompido -> boot usa perfil anterior. NA04 NWD reinicia e regrava agudos -> coordenador espera e revalida. NA05 re/chamada -> nenhuma escrita. NA06 perfil de outro fingerprint -> bloqueio. NA07 DSP AA sem PCM -> status READY, nao ACTIVE. NA08 FM sem DSP -> botao BassBoost digital disabled. NA09 clipping -> limite respeitado.

## BT/Blackbox
NB01 celular SPP desconecta com OBD em s0 -> s0 preservado. NB02 OBD desconecta realmente -> s0 fechado. NB03 slot pendente vs vinculado -> exato prevalece. NB04 GOC reinicia e OBD fica stale -> UI descreve e BlackBox salva evento. NB05 ring cheio -> drop count, nao OOM. NB06 app morre durante ZIP -> arquivo parcial/retomada. NB07 campos PII em payload -> mascarados.

## CAN/Trip
NC01 trip reset falso -> sem TX. NC02 0x8F 0x34 nunca vira reset. NC03 TripB muda apos reset -> gate falha. NC04 km<5 -> sem fator novo. NC05 avg OEM stale -> nao calibra. NC06 janela distancia divergente -> rejeita. NC07 fonte voltagem ausente -> sem grafico. NC08 horario `0xA6` nao comprovado -> sem envio. NC09 zero km marcha lenta -> nao inventa litros OEM. NC10 viagem antiga -> historico intacto.

## UI/sistema
NU01 re sobre AA + Blackbox aberta -> camera prioridade. NU02 drive ativo + Wheel Learn -> wizard bloqueado. NU03 AVD 1024x600 font1.15 -> controles completos. NU04 falta permissao BT -> estado correto, nao crash. NU05 falha storage -> diagnostico degrade e app continua.
