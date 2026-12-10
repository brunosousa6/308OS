# Fontes externas e limite de inferencia

- https://github.com/prototux/PSA-RE : T7, AEE2004, catalogo de frames/diagnostico, dados incompletos ou alternativos, verificar heranca variante. Consulta publica 10/12/2026.
- https://explorer.openleo.org : interface do mesmo universo PSA para pesquisa/export. Nao foi testada contra a ECU brasileira deste veiculo.
- https://github.com/brendan-w/python-OBD/blob/master/docs/Command%20Tables.md : 012F, 0152, 015E sao PIDs SAE definidos, mas o veiculo documentado no repo 308OS nao os anuncia.
- https://github.com/collin80/SavvyCAN : ferramenta candidata, confirmar instalacao e formatos antes do uso.
- https://github.com/cantools/cantools : parser DBC, avaliar cobertura CAN e normalizacao dos logs.

Base interna: `docs/research/ECU_PIDS_REAIS_20261210.md` e `docs/research/RAISE_TRIP_AB_C07_20261210.md` no `brunosousa6/308OS`, examinados na main 1d3c3bb7 em 10/12/2026. Essas fontes fundamentam o bitmap real e as tramas Raise; nao constituem autorizacao para enviar payload CAN arbitrario.
