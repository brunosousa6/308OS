# Cards


## Onda 0: Segurar a base

| Card | Prioridade | Quem | O que | Depende |
|---|---|---|---|---|
| [C01](C01.md) | P0 | Bruno | Provar a volta: restaurar o original e entrar no recovery sem Android | — |
| [C02](C02.md) | P0 | Bruno | Fechar o repositório e decidir o ADB | — |
| [C03](C03.md) | P0 | Agente | Rodar no CI os testes de ROM que hoje são pulados | — |
| [C04](C04.md) | P0 | Agente | Volume inteligente não pode subir sozinho | — |
| [C05](C05.md) | P0 | Bruno | Fechar o campo da ROM 1.0 que já está no carro | — |

## Onda 1: Cumprir o que a 1.0 prometeu

| Card | Prioridade | Quem | O que | Depende |
|---|---|---|---|---|
| [C06](C06.md) | P0 | Agente | Calibração e Caixa-preta visíveis em Carro > Mais | — |
| [C07](C07.md) | P0 | Agente | Painel de calibração ao vivo | C06 |
| [C08](C08.md) | P0 | Agente | Guardar as janelas de calibração | C07 |
| [C09](C09.md) | P0 | Agente | Aplicar e desfazer o fator | C08 |
| [C29](C29.md) | P0 | Agente | Apagar histórico de consumo: marcadas, período ou tudo | — |

## Onda 2: Ponte do celular e WhatsApp

| Card | Prioridade | Quem | O que | Depende |
|---|---|---|---|---|
| [C10](C10.md) | P0 | Bruno | Prova de mesa: celular real com o notebook | — |
| [C11](C11.md) | P0 | Agente | Trazer o núcleo da ponte para o app | C10,D1 |
| [C12](C12.md) | P0 | Agente | Serviço que mantém a ponte viva | C11 |
| [C13](C13.md) | P0 | Agente | Tela Celular: parear, testar, desligar | C12 |
| [C14](C14.md) | P0 | Agente | Cartão do WhatsApp na Home | C12 |
| [C15](C15.md) | P1 | Agente | Botão Ouvir: ler a mensagem em voz alta | C14,D2 |
| [C16](C16.md) | P1 | Agente | Responder: frases prontas e voz pelo Android Auto | C14 |
| [C17](C17.md) | P2 | Agente | Bateria do celular e "você esqueceu o celular" | C12 |

## Onda 3: Mais do Android Auto

| Card | Prioridade | Quem | O que | Depende |
|---|---|---|---|---|
| [C18](C18.md) | P1 | Agente | Motor: receber chamadas pelo canal PhoneStatus | — |
| [C19](C19.md) | P1 | Agente | Cartão de chamada com nome e foto | C18 |
| [C20](C20.md) | P1 | Agente | Navegação com faixas, chegada e distância total | C18 |
| [C21](C21.md) | P1 | Agente | Trazer correções do Open Headunit 4.2 | — |

## Onda 4: Estrada e carro

| Card | Prioridade | Quem | O que | Depende |
|---|---|---|---|---|
| [C22](C22.md) | P1 | Agente | Base de radares offline | D3 |
| [C23](C23.md) | P1 | Agente | Aviso de radar na Home e sobre o Android Auto | C22 |
| [C24](C24.md) | P2 | Agente | Diário do carro: manutenção, abastecimento e custo por km | — |

## Onda 5: Telas e animações

| Card | Prioridade | Quem | O que | Depende |
|---|---|---|---|---|
| [C30](C30.md) | P0 | Agente | Fotografar todas as telas e medir o custo de cada uma | — |
| [C31](C31.md) | P1 | Agente | Troca de tela sem piscar e avisos no lugar certo | C30 |
| [C32](C32.md) | P1 | Agente | Letra maior e toque maior onde se usa dirigindo | C30 |
| [C33](C33.md) | P1 | Agente | Animação que informa, sem gastar a central | C30 |
| [C34](C34.md) | P1 | Agente | Menos telas repetidas e gráficos que respondem ao toque | C29,C30 |
| [C35](C35.md) | P2 | Agente | Janelas do próprio 308 OS no lugar das do Android | C31 |

## Onda 6: Tanque e caixa CAN

| Card | Prioridade | Quem | O que | Depende |
|---|---|---|---|---|
| [C36](C36.md) | P0 | Agente | Tanque calculado, já sem peça nenhuma | — |
| [C37](C37.md) | P1 | Bruno | Provar o nível real na tomada de diagnóstico | — |
| [C38](C38.md) | P1 | Agente | Ler a BSI: tanque, óleo, bateria e revisão | C36,C37,D5 |
| [C39](C39.md) | P0 | Agente | Tela Caixa CAN: tudo o que ela manda, ao vivo | — |
| [C40](C40.md) | P1 | Agente | Aprender um comando: gravar o que a tela da NWD envia | C39 |
| [C41](C41.md) | P1 | Agente | Botões de controle, só para comando aprendido | C40,D6 |
| [C42](C42.md) | P1 | Agente | Relógio do painel certo | C39 |
| [C43](C43.md) | P2 | Bruno | Opcional: escuta direta no CAN de conforto | C37 |

## Onda 7: Fechar a ROM 1.1

| Card | Prioridade | Quem | O que | Depende |
|---|---|---|---|---|
| [C44](C44.md) | P0 | Bruno | ROM já sai com o CanAllInOne 26.10.30A e o modelo Keep Host Mid (BLOQUEADO: aguarda o Bruno no carro) | — |
| [C25](C25.md) | P0 | Agente | Ensinar o app a reconhecer a ROM 1.1 | — |
| [C26](C26.md) | P0 | Agente | APK de produção assinado com chave própria | D4 |
| [C27](C27.md) | P0 | Agente | Candidata 1.1.0: medir e congelar | C03,C04,C25,C29,C30 |
| [C28](C28.md) | P0 | Bruno | Gravar a ROM 1.1 uma única vez | C01,C05,C27 |
