# 308 OS - Auditoria tecnica da ROM 7.1.1 e plano de otimizacao

Data: 2026-12-09
Repositorio analisado: https://github.com/brunosousa6/308OS
Commit publicamente analisado: `08d8d3271b` (2026-12-08)
Plataforma: K2001N / Allwinner T3-R40 / Android 7.1.1 API 25 / 2 GB RAM

> ESCOPO: auditoria estatica das receitas, scripts e relatos versionados no GitHub. A imagem .img montada por Claude no PC NAO foi fornecida, nem disponibilizada no GitHub. Portanto, as observacoes sobre a imagem real sao HIPOTESES A CONFERIR. Nenhuma prova de boot ou de recuperacao e afirmada aqui.

## Veredito executivo

A esteira de producao offline e promissora, mas o produto ainda nao equivale a uma ROM otimizada e integrada com os dados da caixa Raise. A receita minima publica injeta apenas o 308 OS Shell e duas propriedades de sistema; a imagem por si so nao torna disponiveis Trip A/B, autonomia ou consumo medio. A instalacao continua BLOQUEADA porque recuperar /system apos falha de boot ainda nao foi comprovado fisicamente.

### Prioridade P0 - corrigir antes de qualquer candidatura instalavel

1. **Versionamento da imagem**: `rom/308os-7.1-0.4-minimo.json` na main incorpora o APK 0.6.2-alpha vc23; a ultima versao fisica confirmada e 0.8.3-alpha vc33. Conferir a receita LOCAL e o APK REAL DENTRO da nova imagem. Regenerar receita a partir do APK mais novo APROVADO, com SHA256 e certificado validados, sem presumir que uma atualizacao em /data prevalecera depois de reset.
2. **Integridade ext4 com falha obrigatoria**: `rom/check_images.sh` usa `e2fsck -fn ... || true` e apenas registra os logs. Fazer o verificador retornar falha nas condicoes graves reais, usando codigos de retorno e classificacao explicita; preservar excecoes justificadas para avisos originais, sem silenciar corrupcao. Validar tipo ext4, superbloco, estruturas, xattrs, modos, UID/GID, symlinks e arquivos essenciais. O `rom/inject.sh` hoje filtra apenas linhas de `e2fsck` terminadas em `? no`; isso nao cobre todo erro possivel.
3. **Protecao do destino de build**: `rom/inject.sh` so recusa `OUT` iniciando em `/dev/`. Restringir saida a diretori​o de artefatos aprovado, usar caminho canonico, recusar symlink em `OUT` ou `OUT.part`, recusar destino preexistente e arquivos especiais, remover `.part` apos TODA falha. Jamais tocar o original ou volumes/dispositivos. Rever quoting, variaveis e testes adversariais.
4. **Diff allowlist e proveniencia**: comparar imagem candidata vs origem autenticada. Aprovar somente o APK do 308 OS, as propriedades aprovadas e eventuais arquivos declarados. Se framework, kernel, recovery, carconfig, drivers, radio, GOC, CAN, camera, MCU, Play/GMS, update e componentes de seguranca sofrerem alteracao, BLOQUEAR.
5. **Recuperacao**: R0 e R1 nao substituem R2. R2 (recovery e restauracao do /system) nao foi demonstrado na central; R3 FEL/OTG tambem nao. Nenhum arquivo de instalacao automatica em pendrive; nenhuma escrita no carro ou MCU enquanto a recuperacao nao for comprovada.
6. **Identificacao precisa dos builds**: criar `manifest.json` com imagem fonte SHA256, imagem candidata SHA256, perfil, commit, APK SHA256, signer, versionCode, versao Android, operacoes, ferramentas, testes, status de boot e de recovery. Sem `PASSOU_CAMPO` se apenas rodou no PC.

### Prioridade P1 - desempenho, confiabilidade e objetivo funcional

7. **Processo unico do 308 OS**: o ensaio de 2026-12-08 observou dois processos do launcher, um vc27 orfao, disputando ELM327 e bloqueando o SQLite. Corrigir o ciclo de vida e o orquestrador de atualizacao, criar uma unica instancia proprietaria do polling OBD/trip e teste de parada/reinicio sem processos antigos. Isso pode melhorar o OBD sem mudar a ROM.
8. **Teste A/B dos adaptadores Bluetooth**: testar o novo adaptador na mesma central em TouchScan e 308 OS, com captura de `connect`, `AUTH_FAIL`, taxa de PIDs validos, maior intervalo sem RPM, reconexoes e coexistencia HFP/A2DP. Nao atribuir a falha ao firmware sem separar hardware ELM, pareamento e stack GOC.
9. **Debloat por medicao**: Chrome e YouTube somaram ~241 MB RSS numa coleta de 2026-11-29. Primeiro medir uso atual e executar desativacao REVERSIVEL de um componente por vez na ROM original, somente com autorizacao em campo. Nao remover GMS, Phonesky/Play, WebView, servicos NWD, `hdback.catchpic`/`preview360` ou aplicativos ligados a camera e re. Chrome nao foi identificado como provedor WebView da ROM; isso nao prova ausencia de dependencia dinamica.
10. **CPU/GPS**: no diagnostico offline, a thread de GPS nativa parecia consumir ~200% CPU no `system_server`. Validar consumo ATUAL, cargas por thread e efeito real antes de editar drivers, propriedades GPS ou desabilitar localizacao. E um possivel ganho grande, mas por enquanto apenas hipotese de causa.
11. **Raise Vehicle Bridge com prova de dados**: o TripInfo fica em callbacks internos do `com.nwd.can.setting`; a API Binder externa nao oferece os campos completos. A receita ROM minima NAO inclui bridge. Investigar um canal de observacao nao destrutivo em laboratorio, decodificar quadros 0x33/0x34/0x35 e medir disponibilidade, unidade, atualizacao e fidelidade antes de integrar. Nao abrir a `ttyS4` em paralelo ao servico original, nao substituir APK NWD assinado pela plataforma e nao habilitar TX 0x8F/tx5 sem decisao separada. `canapp_debug` pode envolver auto-upload de logs: evitar producao e verificar rede desligada nos ensaios.
12. **Audio e Android Auto**: conservar o HAL NWD, GOC, DSP e Headunit Reloaded. O AA passou em campo com parametros conservadores, mas FM/BT nao foram testados integralmente. Medir boot, memoria, troca AA-FM-BT, re e underruns; nao alterar sample-rate/DSP so por existirem diferencas de configuracao.

### Prioridade P2 - refinamento apos P0/P1

13. Comparar `minimo` vs `conservador` com metricas reproduziveis e modulos desabilitados um a um; nao promover `experimental` por suposicao.
14. Reduzir servicos de inicializacao apenas quando identificados processos comprovadamente dispensaveis, com efeito sobre CPU, memoria, boot e comportamento de ACC.
15. Melhorar observabilidade e diagnosticos: fonte do dado (OBD, NWD/CAN, estimado), timestamp, idade/TTL, falha de origem, firmware/certificado/versao e contador de reconexoes.
16. Criar teste de compatibilidade entre app de `/system/app` e atualizacao de `/data/app`, incluindo reboot, reset de app e retomada do HOME original como contingencia.

## Procedimento para o Claude Code: auditoria offline da imagem REAL

1. Localizar imagem `system*.img` produzida nesta sessao e registrar data, tamanho, caminho canonico e SHA256; NAO presumir que o nome ou arquivo existente e a versao correta.
2. Localizar `manifest.json`, `SHA256SUMS`, `DIFF_REPORT`, logs de `e2fsck`, receita exata utilizada, `APK` e `git rev-parse HEAD` do workspace. Se faltar algum, registrar AUSENTE.
3. Comparar SHA256 da base com backup `session_20261127_175531` e com o manifesto; nao depender apenas do filename ou de hashes truncados.
4. Extrair SOMENTE PARA INSPECAO o manifesto e pacote do Shell da imagem candidata usando debugfs sem `-w` e rodar verificacao de assinatura (`apksigner verify --print-certs`) e `aapt dump badging` ou ferramenta equivalente. Comparar com o APK vc33 aprovado e registrar versoes/hashes reais. Nunca assinar novamente com chave diferente.
5. Comparar a arvore e metadados com a base; `check_images.sh` deve gerar relatorios, mas `e2fsck` deve ser gate efetivo, sem ignorar resultado de erro.
6. Executar unitarios de toolkit e ROM, CI Android API25, testes de compatibilidade HOME/Bluetooth/OBD/SQLite e simulacoes de erro. AVD nao substitui K2001N.
7. Entregar `docs/reviews/ROM_AUDIT_REAL_2026-12-09.md` com resultados em CONFIRMADO, PROVAVEL ou NAO TESTADO, lista priorizada e decisao `APROVADO_OFFLINE` ou `REPROVADO_OFFLINE`. Mesmo `APROVADO_OFFLINE` nao libera flash.
8. Corrigir P0 em branch isolada, usar testes de regressao, commit e push com evidencias. Tratar melhorias P1 em branch ou etapas separadas, evitando misturar refatoracao ampla com o candidato minimo.
9. Manter pendrive inerte de STAGING, sem `update.zip`, `nwd_update_param.xml`, scripts de atualizacao, gatilhos, nem alegacao de OTA pronta.

### Comandos indicativos SOMENTE no PC/WSL, para arquivos comuns

```bash
sha256sum <imagem-candidata.img> <system-original.img>
python3 rom/check_essentials.py rom/308os-7.1-0.4-minimo.json
DRY_RUN=1 bash rom/inject.sh <receita.json> <system-original.img> <saida-na-pasta-de-build.img>
bash rom/check_images.sh <system-original.img> <imagem-candidata.img> <diretorio-de-relatorios>
# Revisar logs; NAO usar retorno zero do check_images.sh atual como prova de integridade.
```

## Evidencias do repositorio

- Receita minima: https://github.com/brunosousa6/308OS/blob/main/rom/308os-7.1-0.4-minimo.json
- Receita conservadora: https://github.com/brunosousa6/308OS/blob/main/rom/308os-7.1-0.4-conservador.json
- Injetor: https://github.com/brunosousa6/308OS/blob/main/rom/inject.sh
- Plano do injetor: https://github.com/brunosousa6/308OS/blob/main/rom/inject_plan.py
- Verificador de imagem: https://github.com/brunosousa6/308OS/blob/main/rom/check_images.sh
- Dependencias NWD e RAM: https://github.com/brunosousa6/308OS/blob/main/docs/firmware/ROM71_DEPENDENCY_MAP.md
- ROM status: https://github.com/brunosousa6/308OS/blob/main/docs/firmware/ROM71_CANDIDATE_0.4.md
- Anomalia GPS: https://github.com/brunosousa6/308OS/blob/main/docs/firmware/ROM_BUILD_PLAN.md
- Raise TripInfo: https://github.com/brunosousa6/308OS/blob/main/docs/research/NWD_TRIPINFO_RE.md
- OBD e processos duplicados: https://github.com/brunosousa6/308OS/blob/main/docs/field/AUDIO_BORDO_2026-12-08.md
- Recovery: https://github.com/brunosousa6/308OS/blob/main/docs/recovery/RECOVERY_CHECKLIST.md

## Regra de decisao

Proxima fase fisica somente apos: integridade real da imagem comprovada + firmware original verificavel + recovery/restauracao R2 funcional demonstrada na placa + aprovacao especifica da instalacao. Se qualquer uma falhar, manter trabalho offline. Evitar flashear bootloader, recovery, kernel, carconfig ou MCU.
