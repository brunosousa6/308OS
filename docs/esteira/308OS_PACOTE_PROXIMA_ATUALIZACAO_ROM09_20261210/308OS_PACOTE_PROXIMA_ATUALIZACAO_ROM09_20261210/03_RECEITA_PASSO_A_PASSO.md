# 03 — Receita passo a passo (quase “receita de bolo”)

## Regra de execução
- Claude Code = executor principal.
- Trabalhar em branch dedicada.
- Subir agentes menores para inspeções paralelas e tarefas mecânicas.
- Sempre commitar por blocos fechados.
- Não avançar visualmente sem antes estabilizar a base de dados do veículo.

---

## ETAPA 1 — inventário do código (obrigatório)
Antes de editar, rodar busca local e documentar onde estão os pontos-chave.

### 1.1 Localizar Home e ECO
Rodar algo equivalente a:
- `rg -n "SEM REFERÊNCIA|AGUARDANDO DADOS|ECO|Viagens e Custos|Desde a partida"`
- `rg -n "Autonomia|Arrefecimento|Faróis ligados|Aberturas"`

Objetivo:
- localizar o composable/widget/screen da Home;
- localizar o componente do card ECO;
- localizar a fonte dos dados exibidos na Home.

### 1.2 Localizar telas de viagens/gráficos
Rodar algo equivalente a:
- `rg -n "Consumo diário|Maior km/L é melhor|Exportar CSV|Resumo|Gráficos|Viagens"`

Objetivo:
- localizar tela de analytics/trips;
- localizar filtros de período;
- localizar engine de agregação.

### 1.3 Localizar integração NWD/CAN/OBD
Rodar algo equivalente a:
- `rg -n "addCanCarInfoCallBack|addCarInfoCallBack|bindService|mInstantanSpeed|OBD|ELM327|010D|010C"`
- `rg -n "CanBus|CarInfo|VehicleData|speed|rpm|coolant|distance"`

Objetivo:
- mapear serviço NWD;
- mapear repositório de dados do veículo;
- mapear política de prioridade entre CAN, OBD e GPS.

Entregável da Etapa 1:
- um markdown curto listando arquivos-chave e o papel de cada um.

---

## ETAPA 2 — consolidar modelo de dados do veículo

### 2.1 Criar/ajustar camada central única de telemetria
Se ainda não existir, concentrar numa camada única algo como:
- `VehicleSignalRepository`
- `VehicleSignalSnapshot`
- `SignalSource` (`CAN`, `OBD`, `GPS`, `ESTIMATED`)

Cada sinal importante deve carregar:
- valor;
- timestamp;
- source;
- quality/confidence;
- validade.

Sinais mínimos:
- velocidade;
- rpm;
- temperatura motor;
- autonomia;
- distância da viagem;
- consumo instantâneo;
- consumo médio da viagem;
- nível/estado de combustível (quando houver);
- portas/faróis/aberturas (se suportado).

### 2.2 Política de prioridade por sinal
Definir claramente:
- **velocidade**: CAN > OBD > GPS > 0
- **rpm**: CAN (se houver) > OBD
- **temperatura do motor**: OBD
- **autonomia/distância total do computador de bordo original**: fonte do carro original / calculado / estimado

### 2.3 Nunca misturar origem sem rotular
A UI deve continuar exibindo “ao vivo / estimado / original / provável”, mas de forma consistente.

---

## ETAPA 3 — fechar a integração CAN

### 3.1 Confirmar se o app já recebe callback com payload útil
No ponto de integração NWD, logar temporariamente:
- callback recebido;
- id/quadro bruto (se disponível);
- valor já interpretado;
- tempo desde a última atualização.

### 3.2 Se o callback vier “pobre” demais, criar fallback controlado
Se o contrato com a central não entregar velocidade pronta, criar fallback no app para:
- consumir o melhor dado já publicado pela integração NWD;
- ou, se houver acesso ao quadro bruto / wrapper, interpretar `0x7D` atrás de feature flag.

### 3.3 Decoder experimental do `0x7D`
Implementar sob feature flag, sem acoplar cegamente:
- raw = combinação little-endian dos bytes centrais do quadro `0x7D`;
- velocidade candidata = `raw / 100.0`;
- aceitar apenas se:
  - 0 <= valor <= 250 km/h;
  - coerente com transição temporal;
  - coerente com GPS/OBD dentro de janela de tolerância.

### 3.4 Telemetria comparativa
Durante a validação, logar algo como:
- `speed.canCandidate`
- `speed.obd`
- `speed.gps`
- `speed.selected`
- `selectedSource`

### 3.5 Objetivo prático
A UI não precisa “saber” a bagunça interna.
Ela só deve receber um `SpeedState` confiável e bem rotulado.

---

## ETAPA 4 — corrigir o indicador ECO da Home

### 4.1 Encontrar a regra atual
Descobrir exatamente:
- de qual tabela/cache/lista ele lê;
- qual período exige;
- qual métrica compara;
- quais condições levam a “sem referência”.

### 4.2 Unificar com a engine da tela de 7 dias
Se a tela de 7 dias já consegue montar barras e médias, o card ECO deve usar a **mesma base consolidada**, não uma lógica paralela.

### 4.3 Regra sugerida do ECO
Definir dois conceitos separados:

#### Referência semanal
- usar os **últimos 7 dias completos anteriores ao dia atual**;
- considerar apenas dias com combustível/viagem válida;
- exigir mínimo de cobertura (ex.: >= 3 dias válidos ou >= X km).

#### Avaliação da viagem atual
- usar consumo médio da viagem atual após aquecimento mínimo;
- exigir distância mínima (ex.: >= 2 km ou >= 5 min) antes de avaliar;
- até lá, mostrar `Aguardando dados`.

### 4.4 Estados esperados
O card ECO deve ter estados explícitos:
- `sem histórico`;
- `aguardando dados da viagem atual`;
- `melhor que a referência`;
- `na referência`;
- `pior que a referência`.

### 4.5 Visual do ECO
Não depender só de texto.
Mostrar:
- ícone/folha;
- uma frase curta;
- diferença percentual ou delta simples;
- microtexto explicando base usada.

Exemplo:
- `ECO · nesta viagem`
- `4% melhor que sua média semanal`
- `base: 7 dias completos`

---

## ETAPA 5 — Home V2

### 5.1 Problema atual
A Home tem potencial, mas ainda está visualmente “espremida”.

### 5.2 Direção
A Home deve ter 4 blocos principais:
1. **Status do carro** (velocidade, autonomia, arrefecimento)
2. **ECO / condução**
3. **Viagem atual**
4. **Mídia / AA**

### 5.3 Ajustes sugeridos
- reduzir texto auxiliar muito longo;
- retirar microdetalhes que não ajudam ao dirigir;
- aumentar contraste dos números principais;
- deixar a faixa “desde a partida” mais organizada em 4 ou 5 células bem alinhadas;
- transformar o botão “Viagens e Custos” em CTA mais limpo.

### 5.4 O que não fazer
- não encher a Home com mais cards;
- não usar duas linhas de explicação por métrica principal;
- não depender de scroll vertical na Home.

---

## ETAPA 6 — Viagens/Gráficos V2

### 6.1 Problema atual
Tela rica, mas o topo está sobrecarregado.

### 6.2 Refatoração sugerida do topo
Separar em 3 faixas lógicas:
- **período**: hoje / 7 dias / 30 dias / tudo
- **seção**: resumo / gráficos / viagens
- **modo**: real / simulado / exportar

Evitar repetição do mesmo filtro em mais de um lugar.

### 6.3 Gráfico de barras
Melhorar:
- rótulos mais claros;
- linha de referência mais visível;
- estado de dia sem combustível diferente de dia zero real;
- destaque do dia selecionado.

### 6.4 Card resumo inferior
Deixar somente os KPIs relevantes e legíveis:
- consumo médio do período;
- distância;
- litros;
- custo conhecido;
- número de viagens.

### 6.5 Interação
Ao tocar na barra, abrir painel curto do dia com:
- km cobertos;
- litros;
- custo;
- nº de viagens;
- origem/cobertura dos dados.

---

## ETAPA 7 — layout 1024x600 e safe areas

### 7.1 Regra obrigatória
As telas principais de condução **devem caber inteiras em 1024x600 landscape**.

### 7.2 Checklist de layout
- validar top bar;
- validar bottom nav;
- validar margens laterais;
- validar altura útil restante;
- revisar cards altos demais;
- remover scroll desnecessário.

### 7.3 Onde scroll pode existir
Apenas em telas secundárias, por exemplo:
- listas longas;
- settings avançadas;
- diagnósticos extensos.

Mesmo assim, o usuário deve perceber claramente que a tela rola.

---

## ETAPA 8 — performance e limpeza

### 8.1 Meta
Reduzir ruído e composição pesada.

### 8.2 Ações
- evitar recomposição excessiva;
- evitar animações desnecessárias em telas densas;
- revisar charts e gradientes pesados;
- revisar imagens de carro e overlays grandes.

### 8.3 Métrica prática
Buscar jank perceptivelmente menor nas amostras seguintes e interface mais “leve”.

---

## ETAPA 9 — testes finais e evidências
Ver arquivo `06_TESTES_E_GATES.md`.
