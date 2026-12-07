# Próxima visita — medir e decidir

Este roteiro será atualizado pelo Claude com o **candidato realmente produzido**. A referência examinada é `217f1d7`, mas não se deve instalar um APK novo usando o hash da 0.7.0. O trabalho deste pacote é offline; as ações desta seção pertencem à visita posterior, com o operador presente e as autorizações já existentes do projeto respeitadas.

## 1. Saída mínima do trabalho offline

Antes da visita, ter uma única ficha de candidato com versão, versionCode, commit de código, SHA-256 do APK, assinatura, seis arquivos da marca, resultado dos gates, ensaio de banco/retorno e limitações. Guardar a vc28 como referência e a versão anterior compatível para retorno. Falha relevante aberta fica explícita; não promover candidato com uma reprovação escondida.

O roteiro final deve conter comandos **já conferidos na ferramenta atual**, serial explícito, caminhos reais e resultados esperados. Não copiar comandos antigos que a guarda do toolkit não permite. Se o caminho operacional não estiver disponível, registrar o bloqueio concreto antes da visita; isso não impede a conclusão das outras tarefas offline.

### Ficha para cada ensaio

```text
ID / data e fuso / APK, SHA e commit / versão instalada confirmada
firmware / perfil OBD e AA / DSP e EQ / origem campo|sintético|replay|desconhecida
ID de processo, sessão e conexão / início e fim da janela / relógio utilizado
condição inicial / estímulo / esperado / observado / arquivo de evidência
passou | falhou | inconclusivo | não executado / limitação / próxima ação
```

Capturas devem ter janela limitada e identificação de descarte. Arquivos brutos do carro permanecem nos diretórios privados previstos no projeto; relatório versionável recebe só o necessário, com identificadores removidos. Não usar filtragem de terminal que exclua os eventos que permitem calcular início/fim e perdas.

## 2. Preparação e atualização, com o carro parado

1. Confirmar central, firmware, versão instalada e pacote. Conferir hora/fuso e anotar diferenças; não ajustar o relógio no meio de uma captura sem marcar o evento.
2. Executar o procedimento de preparação corrigido em P2-10. Exigir confirmação separada de AA/USB/áudio/OBD e do estado persistente das viagens. `PREPARE_UPDATE` sozinho não comprova parada do processo nem backup consistente.
3. Produzir backup consistente pela estratégia testada no API25. Copiar banco e arquivos de transação necessários quando presentes, ou exportar snapshot consistente. Um `-wal` ausente após fechamento não é erro; um `-wal` ignorado enquanto há dados pendentes pode perder registros. Validar a cópia e conservar o original.
4. Instalar o candidato identificado sem desinstalar o app. Não presumir que qualquer APK de CI tem a assinatura correta. Confirmar versão/assinatura e que o histórico anterior reapareceu.
5. Verificar viagem aberta/retomada, ausência de duplicação e estado de persistência. Preparação cancelada precisa voltar a funcionar normalmente. Se houver erro de armazenamento, conservar a evidência e usar o retorno ensaiado quando necessário.

Não executar downgrade sobre o único banco real como primeiro teste. A compatibilidade já deve ter sido exercitada com banco sintético no emulador; o retorno no aparelho continua sujeito às condições registradas, inclusive eventual perda de metadados novos quando a versão antiga regrava uma linha.

## 3. Sequência dos ensaios

| Ordem | Ensaio | Estado inicial | O que ele resolve |
|---|---|---|---|
| V2-01 | Painéis originais | OBD desligado; app e NWD identificados | Qual atalho abre o relógio Android e qual alcança o menu/tela do carro |
| V2-02 | CAN e TripInfo | OBD desligado; sonda optativa ligada | Onde o dado observável envelhece; diferença entre cadência e latência |
| V2-03 | AA e áudio | OBD desligado; mesma sessão USB | Modos, toque, suspensão, retomada e concorrência com áudio nativo |
| V2-04 | OBD | Baseline preservada; janela declarada | Estabilidade por camada, protocolo, caudas sem dados e cancelamento |
| V2-05 | Volante | Logger passivo; fontes identificadas | Evento e efeito nativo por tecla, sem duplicação pelo app |
| V2-06 | Conjunto e trajeto | Configuração congelada | Viagem com intervalo comparável e comportamento combinado |

A ausência de três conexões OBD elegíveis não invalida os testes de CAN, painel ou AA. Marcar apenas a parte OBD correspondente como inconclusiva. Uma falha que altere inesperadamente a operação do veículo interrompe aquele ensaio; não se tenta corrigi-la por comandos improvisados.

## 4. V2-01 — identificar os painéis

Abrir cada atalho de Ajustes, voltar ao app e registrar a Activity efetiva, uma foto e a função observada. Distinguir explicitamente:

- hora/data da central Android;
- menu Peugeot da NWD;
- ajustes da central, ou fallback Android;
- função que realmente modifica o relógio/configurações da tela superior do carro, caso encontrada.

Um nome de Activity ou uma string encontrada em APK não fecha o último item. Registrar a variante instalada e seleção de modelo. Alteração da hora/configuração do carro só dentro do ajuste solicitado pelo usuário; registrar o valor anterior e conferir o efeito na tela correspondente. Não percorrer menus de fábrica mudando parâmetros para descobrir o que fazem.

**Aceite:** cada botão descreve corretamente o destino que abre. Se a função da tela superior não for localizada, entregar a pesquisa negativa delimitada, sem chamá-la de implementada.

## 5. V2-02 — CAN: medir o caminho certo

Usar a ativação da sonda validada em P2-03. Não ampliar a guarda ADB para permitir `touch` arbitrário. Capturar inicialmente três minutos com a tela nativa de dados fechada e três minutos com ela aberta manualmente; ampliar só se faltar amostra útil para a pergunta definida. Registrar a ordem, condição do carro e ações que mudam campos.

A coleta precisa conter o caminho **TripInfo**, além do CarInfo/velocidade: produção observável do log, recepção, parse/store, modelo e apresentação. Registrar 0x33/0x34/0x35 separadamente, IDs/correlação, relógios, N e descarte. Não coletar só a tag de resumo se ela não permite auditar o resultado.

No relatório, distinguir:

| Observação | Conclusão permitida |
|---|---|
| Callback a cada 1 s | Cadência de entrega; não prova que o dado tem só 1 s de idade |
| Linha já antiga ao ser lida | Atraso observável entre publicação e leitura |
| Parse/store rápido, modelo só atualiza depois | Atraso interno do app, se a mesma amostra foi correlacionada |
| Só existe tempo de entrada no modelo | Não mediu conclusão do modelo nem pixel exibido |
| 0x34 chega apenas com menu nativo aberto | Associação a investigar; não prova qual comando originou a resposta |
| Não existe ID/relógio comum | Latência correspondente é inconclusiva |

Velocidade constante não se prova nova pelo valor constante, nem se prova cache apenas por não mudar. Comparar evidência disponível de aquisição/publicação, origem e fallback. Ajustar limite de idade só com base na semântica da fonte e na distribuição medida; não usar `speed_renew_gap` do próprio algoritmo como única justificativa.

**Aceite:** relatório identifica os caminhos medidos e desconhecidos; dados atrasados continuam atrasados na UI; cenário sem informação suficiente não recebe “tudo rápido”. A sonda fica desligada ao concluir.

## 6. V2-03 — AA e áudio

### Modos na mesma conexão

Com OBD desligado, percorrer **minimizado → aberto → dividido → lado invertido → cheio → minimizado**, sem desconectar o cabo. Conferir ID de sessão/reconexões, áudio contínuo, quatro cantos/bordas e retorno à Home. Em minimizado, não pode haver imagem/touch interceptando a Home; o backend pode manter recursos internos necessários, sem superfície visível indevida.

Conferir que “modo agora” e preferência da próxima conexão têm efeitos distintos. Na tela dividida, AA e dados da viagem precisam usar os mesmos valores, fontes e marcas do restante do app. Se a divisão atual é 65%, conferir os limites efetivos em 1024×600 e o mapeamento de toque; não assumir que o arredondamento dos pixels foi correto.

### Suspensão

Com operador e condições estacionárias previstas no runbook, testar ré, chamada e suas combinações nas duas ordens. Incluir chamada já ativa antes da conexão, sessão que termina/recomeça enquanto a razão permanece, fim de uma razão com a outra ainda ativa e retorno à apresentação.

Observar saída sonora, UI e eventos de estado. Máscara local “suspenso” não prova silêncio físico; ausência de imagem não prova que PCM deixou de tocar. Não usar chamadas para destinatários alheios ao teste; a chamada é conduzida pelos participantes presentes, conforme o procedimento da visita.

**Aceite:** cada razão é conservada até seu término; o fim de uma não libera a outra; não reaparece som acumulado; não há reconexão causada apenas pela troca de modo. Repetir o caso combinado com OBD somente depois de estabelecer a referência com OBD desligado.

### Som e EQ

Salvar a referência nativa antes de ajustar; ela é “estado capturado antes do ajuste do app”, não necessariamente ajuste original de fábrica. Registrar DSP em bypass/ativo, EQ nativo, fonte, volume/ganho e trecho usado.

Fazer A/B do DSP **dentro da mesma fonte**, mesmo arquivo/trecho e volume: referência em bypass, depois a mudança controlada, separadamente no AA e no player próprio. Na fonte nativa, registrar a referência sonora e avaliar somente os controles nativos comprovadamente aplicáveis, preservando valores anteriores. Não há evidência de que o DSP PCM do app processe FM ou Bluetooth nativo. Alterná-lo nessa fonte é teste de ausência de efeito/concorrência, não teste de equalização dela. Comparações entre fontes diferentes precisam registrar diferenças e não isolam sozinhas a causa.

Separar comando enviado, valor refletido pela NWD, passagem de PCM e observação sonora. Registrar ruído, distorção, volume, corte e timbre separadamente. Em restauração parcial/readback divergente, conservar a referência e não afirmar recuperação confirmada.

## 7. V2-04 — OBD com evidência suficiente

Começar pelo perfil baseline preservado, com timeouts e seleção automática de protocolo registrados. Usar três conexões independentes quando ocorrerem naturalmente; reinit `ATZ` dentro da mesma conexão não conta como nova conexão RFCOMM. Não forçar ciclos de ignição nem repetir pareamento/reset até obter um resultado favorável.

Para cada conexão, registrar início do app quando observável, tentativa, abertura, primeiro DATA, confirmação de protocolo, fim da coleta, pausas, reinits e perdas. Planejar uma janela de cinco minutos de observação por conexão sempre que viável. Se a janela for menor, mostrar sua duração e os limites; não extrapolar estabilidade prolongada. ACC→DATA só é calculável se houver evidência de ACC no mesmo domínio de tempo.

Metas **provisórias** já definidas em `docs/plans/OBD01_NOTAS.md`, preservadas como comparação inicial:

| Métrica | Meta baseline | Regra de interpretação |
|---|---|---|
| Primeiro DATA | Até 20 s | Identificar o marco inicial; ATZ concluído não equivale a início do app |
| Maior lacuna de 010C | Até 30 s, motor girando | Contar bordas da janela; não transforma RPM com 29 s de idade em dado ao vivo |
| Reinit do ELM | No máximo 1/conexão | Relatar reabertura RFCOMM e queda USB separadamente |
| Taxa 010C e 010D | Pelo menos 0,5 DATA/s cada | Denominador inclui a janela elegível, com pausas declaradas |
| Taxa 010B | Pelo menos 0,4 DATA/s | Mesma política de janela e perdas |
| 0105 | Intervalo máximo 15 s | Incluir espera inicial e terminal; não calcular só desde o primeiro DATA |
| Protocolo | A5 em três conexões elegíveis | Uma confirmação e duas ausências não aprovam 3/3 |
| Chamadas | Nenhuma escrita OBD em CALL_ACTIVE | Cancelamento deve ser limitado sem encobrir recurso ainda pendente |

Executar o avaliador corrigido. Evidência sintética/replay/desconhecida não fecha a meta física. Faltando marcadores ou cobertura, produzir **inconclusivo**, com a medida ainda necessária. Evidência suficiente de violação produz reprovado, mesmo que outra métrica passe.

O perfil mínimo experimental é um ensaio adicional, desligado por padrão. Compará-lo em outra janela identificada, com condições e demais parâmetros mantidos. Se reduzir 010D por CAN válido, usar metas próprias para esse PID e avaliar **disponibilidade/idade da velocidade do sistema**; não exigir ao mesmo tempo a taxa anterior de 010D. CAN retido, simulado ou vencido precisa acionar fallback na oportunidade prevista. Não aumentar a taxa total para maquiar a comparação.

Se a instabilidade persistir, distinguir transporte, ELM, protocolo e ECU. Cliente de referência no mesmo adaptador pode ser útil depois, um cliente por vez e com condições registradas; não é prova automática de defeito da ROM. Captura de processo GOC, erro nativo ou queda do serviço precisa correlação temporal.

## 8. V2-05 — volante, ainda passivo

Para cada tecla e fonte **AA, local, Bluetooth e FM**, registrar um toque, dois toques separados, pressionamento longo e soltura. Captura inclui ação, extras com tipos, origem, tempo monotônico, sequência, descartes e efeito nativo observado. Duas entradas parecidas podem representar dois toques legítimos.

**Aceite:** matriz reproduzível, sem ação nova do app. Volume e telefone conservam o comportamento nativo previsto. O mapeamento ativo será implementado após essa evidência; códigos de outro projeto/veículo não são a especificação da central.

## 9. V2-06 — trajeto e histórico

Antes/depois, com o carro parado: registrar Trip A/B, unidades, distância acumulada, média e horários, mais Minha viagem. Não zerar Trip A/B para produzir a comparação. Iniciar/finalizar a janela do app de forma explícita quando necessário; descrever diferenças entre as janelas.

Durante o trajeto, apenas coleta passiva previamente preparada. Interação, ajustes e análise ficam para as paradas. Ao terminar, conferir:

- um único registro por viagem, com início/fim/duração coerentes;
- distância registrada separada da distância estimada por retenção;
- média e litros calculados na mesma janela coberta;
- cobertura temporal e de distância, perdas paradas e em movimento;
- fonte/método, preço quando configurado e custo indisponível quando não há cobertura completa;
- persistência após reinício e exportação CSV consistente com tela/resumos.

Se a Trip A tiver começado antes, sua média inteira não é a média da nova viagem. Para acumuladores válidos, sem reset e com unidades conhecidas, pode-se **estimar** a diferença de litros: para distância acumulada `D` em km e média `C` em L/100 km, `L_estimados = D × C / 100`; o consumo no intervalo usa a diferença entre os dois pontos. Com média em km/L, usar `D / C` antes de subtrair. Arredondamento, pouca distância, atualização lenta ou janelas desalinhadas tornam a comparação incerta; calcular/explicitar a resolução antes de julgar o app. Resultado negativo ou impossível é inconsistência da janela, não combustível recuperado.

**Aceite:** comparação no mesmo intervalo e com incerteza declarada. Não prometer uma tolerância percentual antes de medir a resolução e a qualidade das fontes. O caso antigo de 92,1 versus 68 km continua sem causa atribuída até existir evidência correspondente.

## 10. Decisão ao final

| Evidência obtida | Próxima ação |
|---|---|
| Atraso/estado nasce no app | Correção dirigida no app, com a captura virando regressão |
| NWD publica devagar, app entrega rápido | Estudar fonte/API já instalada ou proposta de consulta; não aumentar polling cego |
| Falha de adaptador/ELM provável | Comparação controlada e identificação do dispositivo; sem trocar protocolo por palpite |
| Falha externa reproduzível e correlacionada no serviço/pilha | Documento específico de intervenção e retorno; avaliar menor mudança possível |
| Dados insuficientes | Captura complementar mínima; sem declarar ROM necessária |

ROM só passa a ser candidata com uma limitação fora do app demonstrada, uma alteração específica que a resolva e recuperação testável. Este pacote não autoriza flash.

Consulta CAN do ADR-018 continua uma decisão separada. Depois da análise do binário e da PoC offline, apresentar a operação exata e seus limites ao usuário se ainda for útil. Sem aprovação explícita aplicável, não executar tx5/0x8F. O restante desta visita permanece válido.
