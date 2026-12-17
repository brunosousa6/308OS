# Prova de mesa (F05): celular real e notebook, sem carro

Objetivo: saber em 20 minutos se o cartão do WhatsApp vai funcionar com o seu celular.

## No celular

1. Instale o **KDE Connect** (Play Store ou F-Droid).
2. Abra o app e libere o acesso às notificações. Nas notificações do plugin, deixe só o WhatsApp.
3. Ajuste a bateria do KDE Connect para "sem restrições".
4. Ligue o hotspot e conecte o notebook nele.

## No notebook

Precisa de um JDK 17 ou mais novo, com `java` e `javac` no PATH. No PowerShell, dentro desta pasta:

```powershell
$src = Get-ChildItem CODIGO_REFERENCIA\java\br\os308\shell\link,CODIGO_REFERENCIA\ferramentas -Recurse -Filter *.java | ForEach-Object FullName
javac -encoding UTF-8 -d saida $src
ipconfig    # anote o "Gateway Padrao" do Wi-Fi: e o IP do celular
java -cp saida br.os308.shell.link.LinkProbe 192.168.0.1    # troque pelo gateway
```

Se o Windows perguntar sobre o firewall, permita para o Java. O celular abre a conexão de volta, nas portas 1716 a 1764.

## Roteiro

| # | Ação | Esperado |
|---|---|---|
| 1 | Rodar a sonda | `CODIGO xxxxxxxx` igual ao do celular. Aceite lá |
| 2 | Receber mensagem individual | `WHATSAPP conversa nova` e `respondivel=true` |
| 3 | Receber mensagem em grupo | `grupo=true` |
| 4 | Apagar a tela do celular, esperar 10 min, receber outra | A linha aparece mesmo assim |
| 5 | Parar com Ctrl+C e rodar de novo | `PAREADO` sem pedir código |
| 6 | Rodar com `--responder "teste do carro"` e receber mensagem de alguém avisado | `RESPOSTA entregue ao celular=true` e o texto chega no WhatsApp da pessoa |
| 7 | Desligar e ligar o hotspot, rodar de novo | Reconecta |

O passo 6 responde à **primeira** conversa que chegar. Combine antes com a pessoa.

Sem `--mostrar`, a sonda não escreve o conteúdo das mensagens. A pasta `link_probe` guarda a chave privada: não envie a ninguém nem ponha no Git. Para repetir do zero, apague a pasta e desfaça o par no celular.

## Decisão

- **1, 2, 5 e 6 passaram:** onda 2 liberada.
- **4 falhou:** o celular suspende o app. Rever a bateria antes de seguir.
- **Só 6 falhou:** o cartão sai sem respostas prontas.
- **1 ou 2 falharam:** onda 2 parada. Plano B na ADR-023.
