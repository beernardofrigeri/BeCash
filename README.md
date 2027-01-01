# BeCash

Aplicativo Android offline para acompanhamento de débito, crédito da mesada e objetivos.

## Compilação

É necessário JDK 17 e Android SDK 36 (Android 8.0 ou mais recente no aparelho).
No Windows:

```powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleRelease
```

O APK para instalar no celular é gerado em
`app\build\outputs\apk\release\app-release.apk`. Use o de release: ele é menor
e muito mais fluido que o de depuração (`assembleDebug`).

O release é assinado com a chave de depuração local
(`%USERPROFILE%\.android\debug.keystore`), para atualizar a instalação existente
sem apagar os dados. Guarde uma cópia desse arquivo: com outra chave, o Android
exige desinstalar o app (exporte o backup JSON antes).

Em caminhos com acentos ou sincronizados pelo OneDrive, o Gradle/Android pode
precisar de um caminho sem acentos e de um diretório de build fora da pasta
sincronizada. Nesse caso, passe `-Pandroid.overridePathCheck=true` e
`-PbecashBuildDir=<diretório-local-de-build>`; o APK será gerado nesse diretório.

## Telas

Capturas com dados fictícios (Android 17, tema claro e escuro) ficam em
[`telas-app`](telas-app).

| Início | Objetivos | Início (escuro) |
| --- | --- | --- |
| <img src="telas-app/01-inicio.png" width="240" alt="Tela Início"> | <img src="telas-app/03-objetivos.png" width="240" alt="Tela Objetivos"> | <img src="telas-app/10-inicio-escuro.png" width="240" alt="Tela Início no tema escuro"> |

## Uso

- Em **Mais**, configure o saldo inicial do débito, inclusive quando for zero.
  Um valor positivo é registrado como entrada; não o registre duas vezes.
- A mesada, os extras e os ajustes são registrados em **Mais > Crédito e
  fechamentos**. Após o fechamento, despesas de crédito do período ficam
  bloqueadas; registre correções como ajuste em um mês aberto.
- Objetivos reservam apenas dinheiro do débito. Excluir um objetivo devolve
  sua reserva ao saldo livre e preserva seu histórico.
- O backup JSON inclui os dados financeiros, não a preferência de aparência.
  A importação mescla registros e rejeita conflitos sem substituir os dados
  existentes. O JSON não é criptografado: guarde-o em local seguro.