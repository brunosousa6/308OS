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

## Onda 5: Fechar a ROM 1.1

| Card | Prioridade | Quem | O que | Depende |
|---|---|---|---|---|
| [C25](C25.md) | P0 | Agente | Ensinar o app a reconhecer a ROM 1.1 | — |
| [C26](C26.md) | P0 | Agente | APK de produção assinado com chave própria | D4 |
| [C27](C27.md) | P0 | Agente | Candidata 1.1.0: medir e congelar | C03,C04,C25 |
| [C28](C28.md) | P0 | Bruno | Gravar a ROM 1.1 uma única vez | C01,C05,C27 |
