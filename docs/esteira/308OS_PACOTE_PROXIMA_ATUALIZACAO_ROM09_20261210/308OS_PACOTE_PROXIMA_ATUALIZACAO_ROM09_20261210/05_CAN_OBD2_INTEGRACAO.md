# 05 — CAN e OBD2: o que fazer agora

## Diagnóstico consolidado
### OBD
Está respondendo e entregando valor real.
Manter como base estável e fallback.

### CAN
A central claramente vê tráfego. O problema não é “não existe CAN”. O problema provável está em uma destas camadas:

1. bind/callback do app não recebe o conteúdo esperado;
2. recebe, mas não interpreta/publica corretamente;
3. interpreta, mas a UI continua usando outra fonte;
4. existem estados de confiança/origem impedindo o uso final.

## Estratégia correta
Não trocar tudo de uma vez.
Fazer em camadas.

## Camada A — observabilidade
Adicionar logs internos bem objetivos:
- callback registrado;
- callback acionado;
- payload / campos úteis;
- valor publicado no repositório;
- valor final escolhido pela política de prioridade.

## Camada B — seleção de fonte
Criar política explícita por sinal:

### Velocidade
1. CAN confiável
2. OBD PID 0D
3. GPS
4. zero / indisponível

### RPM
1. CAN confiável (se suportado)
2. OBD PID 0C

### Temperatura do motor
1. OBD PID 05

### Consumo / autonomia
- manter lógica atual, mas rotular origem corretamente.

## Camada C — decoder experimental
### Quadro 0x7D
Implementar feature flag experimental para decodificação candidata da velocidade.

Hipótese de trabalho:
- combinar bytes relevantes do quadro `FD087D03xxxx0000...` em little-endian;
- dividir por 100.

Exemplos observados:
- 4900 → ~49 km/h (GPS ~47)
- 5000 → ~50 km/h (GPS ~48)
- 5200 → ~52 km/h (GPS ~50)
- 5300 → ~53 km/h (GPS ~52)

### Regras de aceitação do valor
- não aceitar saltos absurdos sem plausibilidade temporal;
- comparar com OBD/GPS quando possível;
- manter histórico curto e suavização mínima.

## Camada D — UI
A UI deve exibir a fonte selecionada de forma amigável:
- `CAN ao vivo`
- `OBD-II ao vivo`
- `GPS (fallback)`
- `estimado`

## O que o Claude deve entregar nesta frente
- integração CAN mais observável;
- política de prioridade implementada;
- decoder `0x7D` atrás de feature flag, se fizer sentido no código atual;
- logs de validação e evidências comparativas.
