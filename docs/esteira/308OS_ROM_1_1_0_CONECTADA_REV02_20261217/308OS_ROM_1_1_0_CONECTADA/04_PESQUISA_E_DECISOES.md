# Pesquisa, escolhas e decisões

## Onde a 1.0 está

- Instalada em 17/12/2026 e relida idêntica. Todos os testes de campo continuam pendentes.
- Dos 28 itens que estavam como `NAO_FEITO`, 24 já foram feitos, 3 estão parciais e 1 falta.
- Três falhas que você sentiria no carro: a calibração parece morta ("—" fixo, sem Aplicar, zera ao desligar), calibração e Caixa-preta estão escondidas em Carro > Veículo > Aberturas > Diagnóstico, e o volume inteligente subiria sozinho se fosse ligado.
- Maior risco: voltar ao original e entrar no recovery sem Android nunca foram ensaiados.

## WhatsApp: por que não dá para fazer igual ao player

O Android Auto manda à central os dados da música (título, artista, capa). Por isso o player funciona. Mensagens não: o celular desenha o aviso na imagem e guarda o texto e a resposta com ele. Por isso o cartão usa um segundo caminho, o KDE Connect, pelo hotspot que a central já usa.

A combinação final: o **cartão** mostra quem mandou, lê e responde com frase pronta; o **Android Auto** faz a resposta por voz, no próprio WhatsApp.

## O que foi testado aqui e o que falta

| Item | Situação |
|---|---|
| Ponte contra o KDE Connect de computador 23.08 (protocolo 7) | Pareou, trocou pacotes e reconectou sem novo código |
| Ponte no protocolo 8, o do app atual | Só contra um celular **simulado** por mim: parear, receber, responder, reconectar, recusar certificado trocado |
| Ponte com celular Android real e WhatsApp | **Não testado.** É a prova de mesa |
| Código no emulador ou na central | **Não testado.** Sem acesso ao Gradle neste ambiente |
| Chamadas pelo Android Auto | Decodificador testado com exemplos gerados pelo esquema público, não com captura real |
| Tanque calculado e leitura do bloco C9 | Testados com exemplos montados por mim; BSI real **não testada** |
| Radares | Lido com o arquivo real do Paraná; a regra de aviso só em cenários de teste |

## Ideias avaliadas

| Ideia | Decisão | Motivo |
|---|---|---|
| Cartão do WhatsApp | Entra, onda 2 | Seu pedido; caminho viável |
| Chamada com nome e foto | Entra, onda 3 | O Android Auto já oferece os dados |
| Faixas e hora de chegada | Entra, onda 3 | O motor já lê; falta mostrar |
| Radares offline | Entra, onda 4 | Base aberta com boa cobertura em Curitiba |
| Bateria do celular, celular esquecido | Entra, onda 2 | Quase de graça com a ponte |
| Diário de manutenção | Entra, onda 4 | Junta telas que já existem |
| Correções do Open Headunit 4.2 | Entra, escolhidas a dedo | CPU menor em central lenta |
| Android Auto sem fio | Fora da 1.1 | O Wi-Fi da central só tem 2,4 GHz e divide o rádio com o Bluetooth. Um adaptador USB é o caminho mais simples |
| Clima e mapa on-line | Fora | O Android Auto já faz melhor |
| Cronômetro 0 a 100 | Fora | Pouco uso real; a velocidade atual não tem precisão para isso |
| Zerar Trip A e relógio do painel | Entra como investigação, onda 6 | Há pista nova; botão só com comando capturado |
| Nível do tanque | Entra, onda 6 | Calculado já; real se a BSI responder |
| Apagar histórico | Entra, onda 1 | Quase pronto no banco; falta tela |
| Transmitir no CAN do carro | Fora | Risco alto para pouco ganho |

## Decisões que só você toma

| # | Decisão | Recomendo |
|---|---|---|
| D1 | Dar a permissão INTERNET ao app para falar com o celular | Sim, se a prova de mesa passar |
| D2 | Se a central não tiver voz em português: instalar um motor de voz ou deixar a leitura com o Android Auto | Deixar com o Android Auto |
| D3 | Usar a base comunitária de radares | Sim, desligada de fábrica |
| D4 | Trocar agora a assinatura do APK por uma chave própria | Só depois das ondas 1 a 4 |
| D5 | Autorizar leitura da BSI, parado, para o nível real | Sim, depois da foto da oficina ou do teste no notebook (C37) |
| D6 | Permitir botões que enviam comando pela caixa CAN | Só para comando aprendido no seu carro; começar pela consulta da Trip |

## Pendências da auditoria que ficam fora da 1.1

- O servidor local do toolkit não confere a origem das requisições. Só importa com ele aberto no PC; corrigir antes de usá-lo em rede compartilhada.
- Licença AGPL do motor: o repositório público precisa deixar a licença e a origem claras.

## Fontes e licenças

| Fonte | Versão vista | Licença | Uso |
|---|---|---|---|
| [open-android-auto](https://github.com/mrmees/open-android-auto) | 61eab61 | GPL-3.0 | Esquema dos canais |
| [openauto-prodigy](https://github.com/mrmees/openauto-prodigy) | 3afc5dd | GPL-3.0 | Exemplo de uso do PhoneStatus |
| [Open Headunit](https://github.com/andreknieriem/open-headunit) | ae6b0ab | AGPL-3.0 | Motor atual e correções |
| [KDE Connect Android](https://github.com/KDE/kdeconnect-android) | 754dca5 | GPL-2.0/3.0 | App do celular; referência do protocolo |
| [Pardal](https://github.com/murkiriel/pardal) | 9f78db0 | ODbL | Radares |
| [PSA-RE](https://github.com/prototux/PSA-RE) | b4f092c | Apache-2.0 | BSI, quadros do 308 |
| [PSACANBridge](https://github.com/morcibacsi/PSACANBridge) | 12/2026 | GPL-3.0 | Existência do quadro 0x161 (não confirma o byte do nível) |
| [JunsunPSARemote](https://github.com/morcibacsi/JunsunPSARemote) | 12/2026 | GPL-3.0 | Protocolo da caixa Raise |
| [PyPSADiag, pinos do ELM327](https://github.com/Barracuda09/PyPSADiag/issues/249) | — | ver repositório | Pinos 3 e 8 |
| [Pinagem OBD Peugeot](https://pinoutguide.com/CarElectronics/peugeot_obd_ii_diag_pinout.shtml) | — | — | Pinos 3 e 8 |
| [Kesh Car](https://github.com/Kesh-2k/kesh-car-launcher) | 53ac35d | MIT | Ideias de launcher |

O código deste pacote foi escrito do zero a partir da descrição dos protocolos. Nenhum trecho desses projetos foi copiado.
