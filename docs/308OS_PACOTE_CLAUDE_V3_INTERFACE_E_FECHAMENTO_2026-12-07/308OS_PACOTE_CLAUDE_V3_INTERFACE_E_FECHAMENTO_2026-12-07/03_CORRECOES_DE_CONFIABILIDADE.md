# Correções de confiabilidade — V3

**Base examinada:** `brunosousa6/308OS`, commit `c3c0155ec207bb8475184ba84f7733df869a63a0`, candidato 0.7.1-alpha, versionCode 29. **CI da base:** [47883051690 — concluído com sucesso](https://github.com/brunosousa6/308OS/actions/runs/47883051690). **Data:** 07/12/2026, São Paulo.

Este documento define o trabalho do Claude nesta rodada. A preparação do pacote confirmou os ramos de código descritos por leitura; **não executou as novas reproduções e os testes propostos abaixo**, não compilou um novo APK e não acessou a central. O CI verde é evidência da execução publicada, não de validação física nem de ausência de falhas intermitentes.

Leia a ordem e os contratos em [01_INSTRUCOES_MESTRAS.md](01_INSTRUCOES_MESTRAS.md), as responsabilidades em [02_AGENTES_E_ESFORCO.md](02_AGENTES_E_ESFORCO.md) e o fechamento operacional em [07_ATUALIZACAO_E_VISITA.md](07_ATUALIZACAO_E_VISITA.md). Se o repositório avançou, compare com a base e preserve correções já presentes. Não reaplique uma tarefa resolvida apenas para cumprir a lista.

## 1. Responsáveis e resultado esperado

| Tarefa | Responsável | Modelo / esforço | Resultado obrigatório |
|---|---|---|---|
| **V3-01 — relógio do teste** | C2a | Sonnet / low | Teste de restauração com relógio controlado e igualdade exata |
| **V3-02 — primeira atualização, timeout e retorno** | C1 | Sonnet / medium | Fluxos separados por capacidade, backup anterior à instalação e procedimento ensaiado ou bloqueio concreto |
| **V3-03 — evidência de velocidade CAN** | C2b | Sonnet / medium | Cache recebido recentemente não se transforma em aquisição recente |
| **V3-04 — suspensão AA entre sessões** | C3a | Sonnet / medium | Invariante de áudio sustentada mesmo com callback atrasado e transporte novo |
| **V3-05 — recuperação do EQ** | C3b | Sonnet / medium | Ajuste nativo somente quando a referência permite recuperar seu efeito |

C2a/C2b e C3a/C3b são execuções sequenciais de seus respectivos escopos, não agentes adicionais simultâneos. O principal cede os arquivos compartilhados e integra mudanças. Não editar um arquivo cedido a outro agente. Nenhum agente altera sozinho guardas, permissões, AIDL, `MainActivity`, versão do APK ou documentos gerais de estado.

Nenhuma permissão nova para atuar na central é inferida deste pacote. Verifique autorizações existentes antes de registrar uma pendência. Continue todo o trabalho offline possível; **um candidato pode estar pronto offline e continuar com a instalação bloqueada por uma condição operacional identificada**.

## 2. V3-01 — tornar determinístico o teste de restauração

### Problema confirmado

`RaiseFdTest.storePersistsRealOnly` cria `NwdTripStore` com o relógio real. `restore(saved, 10000)` captura uma leitura monotônica e calcula o carimbo restaurado. A asserção seguinte lê `b.nowMs()` novamente e exige igualdade exata com o carimbo calculado anteriormente. Uma passagem de milissegundo entre as leituras pode falhar sem defeito no algoritmo de restauração. O teste apareceu na execução anterior [47882437277](https://github.com/brunosousa6/308OS/actions/runs/47882437277), que falhou; a execução mais recente passou.

### Execute

1. Leia `RaiseFdTest`, o construtor `NwdTripStore(MonoClock)` e `br.os308.shell.FakeMono`, já existentes.
2. Injete o relógio controlado no teste. Preserve separadas a hora civil gravada e a base monotônica usada para idade.
3. Verifique, com valores conhecidos: quadro real persistido; quadro simulado ausente; `restored=true`; hora civil original preservada; carimbo monotônico igual ao instante controlado menos a idade civil.
4. Avance o relógio e confira que a idade aumenta, enquanto o carimbo restaurado permanece o mesmo. Preserve a rejeição de lixo e datas futuras já coberta pelo teste.
5. Execute o teste dirigido e entregue o resultado ao principal para o gate normal da etapa.

**Não faça:** adicionar `sleep`, afrouxar a igualdade com tolerância arbitrária, repetir a suíte até ficar verde, aumentar timeout ou alterar produção para acomodar esse teste. Não atribua a falha a corrupção do histórico real.

**Aceite:** o teste usa tempo controlado e continua comprovando a transformação entre relógios. Uma leitura de relógio real não decide seu resultado. Revisão do delta e execução dirigida bastam antes do gate normal; não criar uma campanha de repetições sem risco restante concreto.

**Arquivos:** `android/app/src/test/java/br/os308/shell/vehicle/RaiseFdTest.java`; reutilizar `android/app/src/test/java/br/os308/shell/FakeMono.java`. Alterações auxiliares somente se necessárias ao teste, registradas no retorno.

## 3. V3-02 — fechar a primeira atualização e o retorno

### O bloqueio que precisa ser resolvido

Na vc27 (`1f1526e`) e na vc28 (`6ba7db5`), `PrepareUpdateReceiver.execute` termina devolvendo a preparação de AA/OBD. Não produz `trip_backup`, `trip_integrity`, `trip_queue`, `trip_coherent`, `trip_dir` ou `trip_file`. A marca de reinício em `MyTripService.markPlannedRestart` grava uma preferência; **não drena a fila SQLite nem impede novas escritas**.

O roteiro 0.7.1 exige esses campos antes de instalar. Portanto, seguir o roteiro sobre a instalação esperada vc27 para necessariamente no campo ausente. Corrigir essa dependência é parte da entrega; remover a checagem sem uma alternativa equivalente não resolve o problema.

Outros fatos que delimitam as alternativas:

- O repositório legado usa WAL e escrita assíncrona. Cópias sequenciais de db/WAL/SHM enquanto um escritor continua ativo não constituem um instantâneo coerente demonstrado.
- O manifesto vc27 tem `android:allowBackup="false"`; `adb backup` não é uma solução demonstrada para esse pacote.
- A guarda atual permite leituras limitadas, hashes e transferência por caminho absoluto. Não permite `run-as`, `sqlite3`, `su`, `force-stop`, `kill` nem shell arbitrário.
- As notas A4 reconhecem que restauração no banco real e `force-stop` ainda não têm caminho conforme na guarda.

### Execute: diagnóstico de capacidade e dois ramos explícitos

1. Confirme no PC os APKs arquivados, assinantes, versões e códigos legados. Na visita, a versão instalada será confirmada; não assumir que é a esperada.
2. Modele a decisão de atualização com base na versão identificada e na capacidade efetivamente demonstrada. Versão desconhecida ou resposta ilegível não recebe aprovação por semelhança.
3. **Ramo legado, sem backup nativo:** interprete a ausência de `trip_*` como `backup nativo indisponível`. A liberação antiga AA/OBD pode ser verificada separadamente, mas o gate completo continua exigindo um backup consistente por outro método comprovado antes da instalação.
4. **Ramo com backup nativo:** preserve os campos obrigatórios, a validação do arquivo e do manifesto. Timeout, campo ausente, fila pendente, caminho inexistente, cópia parcial ou integridade não comprovada impedem a instalação.
5. Atualize o verificador e seus testes de modo que o relatório diferencie `transporte liberado`, `backup confirmado`, `capacidade ausente` e `instalação liberada`. Um sucesso parcial não pode produzir o último estado.

Não basta `integrity_check=ok`: o conjunto precisa representar um ponto coerente e preservar os registros esperados. Valide integridade, conteúdo, IDs, trechos, hashes e capacidade de restauração em destino descartável. Não abra a única cópia de evidência de um modo que a modifique; preserve o original e trabalhe sobre cópias.

### Execute: procedimento concreto para o legado

Examine as autorizações persistidas, os meios realmente disponíveis na instalação e as guardas. Documente o procedimento completo, com comandos exatos quando forem viáveis, entradas, saídas, precondições e reversão. Uma hipótese é interromper de forma controlada todos os escritores e transferir o conjunto de arquivos; **essa interrupção ainda não tem um caminho conforme demonstrado na base examinada**.

Se faltar uma operação autorizada, prepare e ensaie o procedimento offline antes de solicitar apenas essa operação. A solicitação deverá identificar a regra que a impede e o efeito específico proposto. Não pedir novamente o que já estiver autorizado. Não alterar a guarda, trocar de canal de execução ou substituir o comando por shell genérico para contornar uma recusa.

São proibidos como solução desta tarefa: instalar um APK ponte antes do backup, instalar o candidato e copiar depois, aceitar db/WAL/SHM copiados ao vivo apenas porque `integrity_check` passou, criar `--unsafe` genérico ou substituir o banco completo por CSV sem declarar a perda de escopo.

### Ensaio offline obrigatório

Use instalação legada e SQLite real em API 25, com destino descartável. Prefira o APK original em ABI compatível. Se o ensaio usar o repack x86 descrito nas notas A4, registre isso: ele comprova o comportamento do código de armazenamento nesse ambiente, não o funcionamento do APK ARM original na central.

A fixture deve conter uma viagem fechada, uma aberta, trechos e commits efetivamente presentes no WAL. Registre o que foi confirmado no armazenamento. Escrita apenas em memória ou ainda não concluída não pode ser prometida como salva.

Ensaie:

- captura coerente, validação e abertura/restauração em outro banco;
- escritor ainda ativo e conjunto incompleto;
- transferência interrompida, permissão negada e hash divergente;
- versão sem capacidade, resposta ausente/ilegível e timeout;
- atualização sobre dados legados e retorno com leitura, nova escrita e nova atualização, mantendo IDs e classificações coerentes.

Não regrave o esquema nem mude o algoritmo de viagens para facilitar esse ensaio. Não reclassifique viagens antigas como completas. O retorno à vc27 pode perder metadados novos quando ela regrava linhas com `REPLACE`; preserve essa limitação no roteiro e na apresentação ao usuário. Compatibilidade de abertura não significa retorno sem perda.

### Timeout e entrega

O receiver atual tem orçamento total de 20 s. O timeout do comando no PC precisa exceder esse teto e o overhead de comunicação. Use, por exemplo, 30 s como configuração inicial de ensaio e registre a margem adotada; não a apresente como medição da central. O timeout de transferência de arquivos é independente. Um comando que ultrapassou o limite permanece não confirmado.

Entregue o ramo legado, o ramo com backup nativo, o verificador utilizável e o relatório de ensaio. Não deixe `python -I -c "..."` ou outro pseudocomando no caminho crítico. Se nenhum procedimento conforme puder ser concluído, registre **`INSTALAÇÃO BLOQUEADA — condição específica`**, anexe o procedimento concreto pendente e conclua as outras frentes. A instalação não vira liberada apenas porque o APK foi gerado.

**Arquivos:** `tools/prepare_check.py`, testes correspondentes, roteiro específico da primeira atualização e documentos de visita. `PrepareUpdateReceiver`, `MyTripService`, guardas e scripts compartilhados dependem de cessão do principal.

## 4. V3-03 — distinguir recepção de aquisição da velocidade CAN

### Comportamento atual

`NwdCarMerger.sigOf` reúne velocidade instantânea, velocidade média e unidade. O código considera mudança desse conjunto e também repetição integral recente para renovar evidência. Depois de confirmado, `repeatLive` aceita um quadro idêntico recebido até 3 s após a última evidência, atualiza os carimbos e permite que uma sequência de cache repetido a cada 1 s permaneça fresca indefinidamente.

Corrija também a descrição “só uma mudança real do valor confirma”: ela não representa o código atual. **Mudança de média ou unidade, isoladamente, não prova nova aquisição da velocidade instantânea.** A associação entre campos no objeto não substitui evidência do evento de aquisição relevante.

### Contrato obrigatório

1. Identifique separadamente recepção no app, publicação pelo serviço e aquisição do sinal, quando cada informação realmente existir.
2. Não fabrique um contador de aquisição incrementando a cada callback. Não renomeie hora de leitura como hora de aquisição.
3. Um objeto repetido recentemente, sem prova de nova aquisição, não pode renovar a qualidade `VALID` usada para distância, consumo ou redução de consultas OBD.
4. Velocidade numericamente constante deve continuar válida quando houver evidência confiável de nova aquisição. Exigir mudança numérica como regra universal também é incorreto.
5. Quando a fonte não oferece essa prova, mantenha a limitação explícita: o dado expira desde a última evidência válida, aparece retido/antigo e dá lugar ao fallback válido. Ausência das duas fontes produz ausência de dado, nunca zero ou “parado” inventado.

### Execute

Trace `sigChanged`, `repeatLive`, `at`, `rx`, `evAt`, origem e geração até seus consumidores. Construa a reprodução de cache contínuo antes do reparo. Investigue apenas os timestamps, identificadores e eventos disponíveis nos caminhos já comprovados da NWD; nenhuma nova consulta CAN é autorizada.

Se não houver sinal confiável de aquisição, aplique a política conservadora acima. Não mantenha repetição como evidência positiva para esconder a queda de disponibilidade. Preserve valor retido e sua idade para apresentação, sem fazê-lo passar por atual no cálculo. O limite de 3 s continua sujeito à calibração física; não o aumente apenas para fazer testes ou telas parecerem melhores.

### Casos de aceite

| Caso | Resultado esperado |
|---|---|
| Primeiro quadro após rebind e 2–4 repetições | Sem confirmação indevida por mera repetição |
| Cache integral idêntico por 30 s | Não renova indefinidamente a aquisição |
| Confirmado → silêncio → mesmo valor | O silêncio não desaparece na nova recepção |
| Porta/temperatura mudam; velocidade não é adquirida | Velocidade não rejuvenece por outro campo |
| Só média ou unidade mudam | Não confirmar aquisição instantânea sem evidência adicional |
| Velocidade constante com aquisição confiável | Valor aceito sem exigir mudança numérica |
| Troca de origem/geração e entrega fora de ordem | Evidência antiga não confirma a nova geração nem regride o estado |
| Relógio civil alterado | Idade monotônica não é reiniciada |
| Fonte CAN expirada | Fallback válido entra; sem fallback, ausência honesta |

Verifique o caminho até `SpeedSample`, `BoardModel`, gravação da viagem e apresentação. Preserve a separação de distância registrada e estimada/retida, as janelas de combustível e a classificação parcial/legado já corrigidas. O perfil OBD `LOW_LOAD` permanece desligado. Não atribua os 92,1 km contra 68 km ao mecanismo sem evidência da viagem física.

**Arquivos:** `vehicle/NwdCarMerger.java`, testes de evidência/idade e consumidores estritamente necessários. `BoardModel`, `BoardFeed`, `VehicleApi`, `MyTripService` e telas são compartilhados; solicitar cessão ao principal antes de editar.

## 5. V3-04 — sustentar a suspensão AA durante troca de sessão

### Risco delimitado

`AaEngineService.onEnded` zera `suspendMask`, abre o portão de PCM e notifica o Shell. O Shell conserva razões de ré/chamada e as reafirma por callback. `CommManager` copia o estado do portão para o transporte novo. As notas A5 admitem uma janela e pressupõem que a reafirmação chega antes do próximo handshake.

A leitura não comprova som indevido pelo transporte antigo, que passa por encerramento. O caso a decidir é **um transporte novo receber áudio antes da reafirmação, enquanto a razão física continua ativa**. Tempo médio de handshake não é contrato de ordenação.

### Execute

1. Crie um teste determinístico que controle a entrega do callback ao Shell e a criação do transporte. Use o caminho real de decisão; não escreva uma segunda implementação que apenas imite a primeira.
2. Ative chamada ou ré, encerre a sessão, retenha o callback, inicie nova sessão e apresente PCM antes de liberar a reafirmação.
3. Observe aceitação/descarte de PCM e ACK. Verificar apenas uma variável de máscara não comprova ausência de processamento de áudio.
4. Se houver contraprova, faça a intenção de suspensão sobreviver até atualização explícita da autoridade, com geração e razões bem definidas. Se não houver, documente a barreira concreta que impede a sequência; “normalmente chega antes” não é suficiente.
5. Teste liberação depois que as razões acabam, incluindo callback antigo, serviço religado e o grace de `UNKNOWN` existente. Evite suspensão presa.

**Aceites:** ré e chamada nas duas ordens; fim de uma razão preserva a outra; nenhuma amostra aceita enquanto a suspensão deve valer; ACK mantido; retomada sem cauda acumulada; minimizar permite som; mudar layout não desconecta/reconecta; `PREPARE_UPDATE` mantém seu encerramento próprio. Não confundir suspensão por ré/chamada com preparação de atualização.

Conclua esse contrato antes da validação final da interface AA. O teste de PC não comprova timbre, volume, mixer ou tempo de reconstrução do AudioTrack no T3; esses itens continuam no roteiro físico.

**Arquivos:** `AaEngineService.kt`, `CommManager.kt`, `SuspendablePcmIngress.kt`, `EmbeddedAaProjection.java` e testes afetados. `MainActivity` e AIDL somente mediante cessão do principal. Evitar reescrita ampla do motor incorporado.

## 6. V3-05 — impedir ajuste de EQ sem retorno demonstrável

### Exceção confirmada

`NwdEqReference.secureBeforeAdjust` chama `captureIfAbsent` e retorna `baseline == null || ensurePersisted()`. Leitura vazia autoriza ajuste. `NwdMediaControl.runOne` só recusa quando esse método retorna false. As notas A5 registram essa decisão, mas ela não permite afirmar que todo ajuste tem referência salva.

Uma referência não vazia também pode conter apenas parte dos campos. Isso não autoriza prometer restauração de parâmetros nunca lidos.

### Execute

1. Faça o ajuste do EQ nativo pelo app depender de referência persistida suficiente para desfazer o efeito do comando solicitado.
2. Quando não houver referência, explique “não foi possível guardar o ajuste atual” e disponibilize o acesso já existente ao painel nativo. Não invente valores de fábrica.
3. Verifique a cobertura por comando. Os tipos 0/1/2 têm efeitos sobre preset/tons e um preset pode recarregar tabela; use a semântica comprovada em `NwdEqBaseline.restorePlan` e nos APKs já analisados. Não presuma independência de campos quando o comando afeta vários.
4. Preserve a primeira referência e seu instante. Se persistir falhar, repita a gravação do mesmo conteúdo; não recapture um estado que o app já possa ter alterado.
5. Mantenha distintas as etapas solicitado, enviado, refletido na leitura e efeito percebido. A referência só é descartada após verificação de restauração do escopo salvo.

**Aceites:** null/vazio implica zero envios; falha de gravação implica zero envios; referência parcial bloqueia comandos sem recuperação demonstrável; retry conserva conteúdo/instante; readback ausente ou divergente conserva referência; restauração parcial é apresentada como parcial. A restrição do EQ NWD não bloqueia reprodução, volume nativo nem DSP do player/AA, que têm caminhos próprios.

Coordene a apresentação dos estados com o agente de interface de áudio depois de fechar o contrato. Nenhum teste de software substitui a comparação sonora no carro.

**Arquivos:** `media/NwdEqReference.java`, `NwdEqBaseline.java`, `NwdMediaControl.java` e testes de EQ/mídia. Telas compartilhadas entram somente após liberação do responsável.

## 7. Entrega e revisão

Cada responsável devolve tarefa, SHA inicial, arquivos alterados, evidência anterior, comportamento posterior, testes executados e limites restantes. Distinguir **implementado**, **comprovado em teste**, **ensaiado em emulador** e **validado na central**. As últimas duas categorias não são intercambiáveis.

O revisor independente examina os diffs e os contraexemplos: não aprova apenas pelo número de testes. O principal integra arquivos compartilhados, executa os gates definidos, atualiza o manifesto do candidato e o roteiro. Alteração de código embarcado exige candidato identificado sem sobrescrever APKs arquivados. As restrições de backup não justificam regredir qualidade dos dados ou esconder avisos na interface.

## Fontes fixadas da revisão

- [Receiver vc27](https://github.com/brunosousa6/308OS/blob/1f1526e54c1cdad97fee5f6414c7f965f618d9eb/android/app/src/main/java/br/os308/shell/PrepareUpdateReceiver.java) · [Receiver vc28](https://github.com/brunosousa6/308OS/blob/6ba7db513a16870f932c594c5437075a282457a2/android/app/src/main/java/br/os308/shell/PrepareUpdateReceiver.java).
- [Manifesto vc27](https://github.com/brunosousa6/308OS/blob/1f1526e54c1cdad97fee5f6414c7f965f618d9eb/android/app/src/main/AndroidManifest.xml) · [Repositório SQLite vc27](https://github.com/brunosousa6/308OS/blob/1f1526e54c1cdad97fee5f6414c7f965f618d9eb/android/app/src/main/java/br/os308/shell/vehicle/SqliteTripRepository.java).
- [Receiver atual e orçamento](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/PrepareUpdateReceiver.java) · [Verificador](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/tools/prepare_check.py).
- [Guarda ADB](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/scripts/lib/Adb308.psm1) · [Notas A4](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/docs/plans/A4_NOTAS.md) · [Roteiro 0.7.1](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/docs/testing/VISITA_CONFIABILIDADE_0.7.1.md).
- [RaiseFdTest](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/test/java/br/os308/shell/vehicle/RaiseFdTest.java) · [NwdTripStore](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/vehicle/NwdTripStore.java).
- [NwdCarMerger](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/vehicle/NwdCarMerger.java).
- [AaEngineService](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/aaengine/src/main/java/br/os308/aaengine/AaEngineService.kt) · [CommManager](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/aaengine/src/main/java/com/andrerinas/openheadunit/connection/CommManager.kt) · [Notas A5](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/docs/plans/A5_NOTAS.md).
- [NwdEqReference](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/media/NwdEqReference.java) · [NwdEqBaseline](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/media/NwdEqBaseline.java) · [NwdMediaControl](https://github.com/brunosousa6/308OS/blob/c3c0155ec207bb8475184ba84f7733df869a63a0/android/app/src/main/java/br/os308/shell/media/NwdMediaControl.java).
