# Primeira atualizacao - bloqueio V3-02

**Estado auditado:** instalada vc27 segundo o ultimo registro, candidata vc30 no PC; nenhuma atualizacao V4 na central. `PREPARE_UPDATE` da vc27 nao tem `trip_*` nem checkpoint de SQLite equivalente ao mecanismo novo. `tools/prepare_check.py gate` precisa continuar recusando a resposta legada.

## O que fazer OFFLINE

1. Confirmar no codigo legado a ausencia de `trip_*` e preparar APK/fixture *Eval* equivalente para emulador API25. Nao comparar somente logs textuais.
2. Construir testes de SQLite WAL com escritor ativo, escritor em pausa, transacoes somente no WAL, mudanca entre hash remoto e copia, pull parcial, base vazia, erro de integridade e dois snapshots diferentes.
3. Se propor janela de `sha256/stat` antes e depois, documentar o que a prova **realmente garante e nao garante**. A igualdade de hash de arquivos lidos sequencialmente nao e prova universal de snapshot atomico com escritor concorrente. Nao chamar de 'backup consistente' se houver risco residual nao resolvido. Nao usar permissao root/desbloqueio em hardware por conveniencia.
4. Usar uma copia descartavel e `PRAGMA integrity_check`; cruzar contagens/IDs quando for possivel. Reavaliar um metodo suportado por codigo legado sem instalar APK ponte; se impossivel sem operacao adicional, registrar bloqueio e pedir aprovacao pontual (sem executar a operacao).
5. Criar verificador `legacy-verify` apenas se houver criterio formal correto e casos negativos passando; caso contrario, registrar procedimento manual bloqueado. Verificador de backup nativo deve continuar estrito.
6. Atualizar roteiro: separar PREPARE legado (transporte) de backup nativo >=vc29 (arquivo + manifesto + SHA + contagem), sem aceitar `trip_backup=ok` apenas do log.

## Nao fazer

- Nao instalar vc29/vc30 para 'ganhar' a funcao de backup antes de proteger o historico vc27.
- Nao remover/desligar guardas `Adb308.psm1`, nao usar shell arbitrario, `am force-stop`, `su`, `run-as` ou comandos equivalentes na central sem **autorizacao especifica posterior**; mesmo autorizada, a operacionalidade do launcher HOME deve ser testada antes.
- Nao fazer rollback na central sem snapshot e aprovacao: vc27 pode perder metadados novos ao regravar linhas.
- Nao confundir backup de particoes de firmware com backup do banco de viagens do app.

## Documentos exigidos na saida

- `docs/testing/VISITA_0.8.X_V4.md`: roteiro aplicavel, marca `BLOQUEADA` ate criterio cumprido.
- Evidencias de emulador (carimbo, versao, comandos permitidos, resultados inclusive negativos), plano de rollback sem falsa promessa de retencao integral.
- Declaracao explicita de **qual condicao falta** para instalar, sem instruir atalho inseguro.
