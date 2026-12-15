# Evidencias consultadas para esta esteira

## GitHub

Base do planejamento: brunosousa6/308OS main d27f55a (2026-12-15 18:45 UTC).
- https://github.com/brunosousa6/308OS/blob/main/docs/rom09/BT_ROOT_CAUSE.md
- https://github.com/brunosousa6/308OS/blob/main/docs/rom09/AUDIO_SOURCE_CAPABILITIES.md
- https://github.com/brunosousa6/308OS/blob/main/docs/reviews/REVIEW_20261215_ROM09.md
- https://github.com/brunosousa6/308OS/blob/main/docs/research/RAISE_TRIP_AB_C07_20261210.md
- https://github.com/brunosousa6/308OS/blob/main/docs/research/TRIP_AB_DELTA.md
- https://github.com/brunosousa6/308OS/blob/main/docs/research/NWD_TRIPINFO_RE.md
- https://github.com/brunosousa6/308OS/blob/main/docs/research/CONSUMO_SPEED_DENSITY_AUDITORIA_20261210.md
- https://github.com/brunosousa6/308OS/blob/main/docs/recovery/RECOVERY_READINESS.md
- https://github.com/brunosousa6/308OS/blob/main/rom/inject.sh
- https://github.com/brunosousa6/308OS/blob/main/rom/inject_plan.py
- https://github.com/brunosousa6/308OS/blob/main/rom/make_recipe_09.py
- https://github.com/brunosousa6/308OS/blob/main/rom/recipe_guard_09.py
- https://github.com/brunosousa6/308OS/blob/main/rom/ota/stage_09.py
- https://github.com/brunosousa6/308OS/blob/main/android/app/src/main/java/br/os308/shell/vehicle/TripRaiseDelta.java
- https://github.com/brunosousa6/308OS/blob/main/android/app/src/main/java/br/os308/shell/vehicle/command/VehicleCommandCatalog.java
- https://github.com/brunosousa6/308OS/actions/runs/49618907958 (CI de d27f55a falhou so no Python; bug WSL path)

## Fonte externa para o controle de reset

Manual Peugeot 308/308 SW, geracao anterior, Servicebox 2012, pp. 57-60 (trip computer e trip reset): https://public.servicebox.peugeot.com/APddb/modeles/308/308_308blsw/ed01-12/en_us/308_308_308blsw_ed01-12_en_us.pdf
No manual, quando trip especifica esta em exibicao, manter a ponta da haste do limpador pressionada >2 s para zerar. E' uma PROCEDIMENTO FISICO, nao um payload CAN; a replicacao CAN ainda precisa ser investigada e provada no carro especifico.

## Fatos / limites

1. Origem original 0x34/35: L/100 km (bruto/10) e km inteiros confirmados em capturas reais; origem 0x33 instantaneo sem amostra valida no log de 06/12. Nao extrapolar validacao 0x34 -> 0x33.
2. Patch BT real reproduz bug e corrige em emulacao de funcao; nao foi rodado no daemon real. Usuario autorizou exatamente essa transicao experimental.
3. A ROM 0.9 COMPAT nao contem patch BT; para este pedido so uma variante NATIVEEXP instalada e aceitada apos prova no carro atende.
4. `Trip A` original do painel e `Trip A/B` do aplicativo/DB sao objetos diferentes. Autozeragem do OEM nao pode apagar nem recalcular viagens historicas.
5. Calibrar SpeedDensity com litros calculados pelo painel e uma REFERENCIA OEM, nao uma medicao de combustivel no tanque. Abastecimento permanece uma verificacao independente.
6. O ambiente ChatGPT onde o pacote foi gerado NAO possui `system.img` ou o ELF privado extraido no computador; este ZIP NAO e ROM instalavel nem inclui binarios. Claude deve construir a imagem no PC local, medir hashes e registrar o resultado.
7. A limitacao de recuperacao sem Android permanece como fato tecnico; nao e impedimento automatico ao teste autorizado, mas deve aparecer no relatorio de risco.
