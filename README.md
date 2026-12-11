# ocr-service

Service autonome qui lit une CIN marocaine à partir d'une photo ou d'un scan :

- **recto** : numéro de CIN, nom et prénom (en caractères latins) ;
- **verso** : zone MRZ (numéro de CIN, nom, prénom, avec contrôle des chiffres de vérification).

Aucune image n'est conservée, et ni CIN ni nom n'apparaissent dans les logs. Le résultat est toujours à relire par une personne.

## Prérequis

- **JDK 25** et **Maven 3.9.x**
- **Tesseract 5** avec le fichier `eng.traineddata` :
  - Windows : installeur UB Mannheim (5.4.0), dossier par défaut `C:\Program Files\Tesseract-OCR` ;
  - Linux : `sudo apt install tesseract-ocr` (`eng.traineddata` est inclus).
- Les **modèles PaddleOCR** (format ONNX), fournis dans le dossier `models/` :

  | Fichier | Rôle | SHA-256 |
  |---|---|---|
  | `det.onnx` | Détection des zones de texte | `4D97C44A20D30A81AAD087D6A396B08F786C4635742AFC391F6621F5C6AE78AE` |
  | `rec_latin.onnx` | Reconnaissance du texte latin | `B20BD37C168A570F583AFBC8CD7925603890EFBCDC000A59E22C269D160B5F5A` |

  Vérification sous Windows : `Get-FileHash models\*.onnx`

## Lancer en local

Depuis la racine du projet (le dossier qui contient `pom.xml` et `models/`) :

```
mvn spring-boot:run
```

Dans un IDE, lancer `OcrServiceApplication` avec la racine du projet comme dossier de travail, sinon `./models` ne sera pas trouvé.

Le service écoute sur le port **8087**. Au démarrage, ces deux lignes doivent apparaître :

```
Moteur OCR pret : tessdata=..., langue=eng
Moteur PaddleOCR pret : ...
```

> **Attention :** si les modèles PaddleOCR ne sont pas trouvés, le service démarre quand même et lit le recto avec Tesseract, **sans erreur**, et beaucoup moins bien. Avant toute mesure, vérifiez que la ligne `Moteur PaddleOCR pret` est bien présente.

## Endpoints

Tous les endpoints reçoivent un fichier en `multipart/form-data`, dans le champ **`fichier`**. Formats acceptés : JPEG, PNG, BMP, TIFF, WEBP ou PDF (1re page), 10 Mo maximum.

| Méthode | Chemin | Rôle |
|---|---|---|
| POST | `/cin/recto` | Lit le recto (CIN, nom, prénom) |
| POST | `/cin` | Lit la MRZ du verso |
| POST | `/cin/auto` | Reconnaît la face envoyée puis la lit |

Documentation interactive : http://localhost:8087/swagger-ui.html

Exemple :

```
curl -F "fichier=@carte-fictive.png" http://localhost:8087/cin/auto
```

Réponse (données fictives) :

```json
{
  "face": "recto",
  "cin": "AB123456",
  "nom": "EL IDRISSI",
  "prenom": "MOHAMED",
  "statut": "A_VERIFIER",
  "alertes": ["Nom et prenom a relire"],
  "dureeMs": 1200
}
```

`statut` vaut `CIN_CONFIRMEE` (verso, MRZ contrôlée), `A_VERIFIER` (au moins un champ lu) ou `ILLISIBLE`.

Les erreurs sont renvoyées au format ProblemDetail (RFC 9457) : 400 (requête invalide), 413 (fichier trop lourd), 422 (fichier non lisible), 503 (moteur indisponible ou service occupé).

## Configuration

| Variable | Défaut | Rôle |
|---|---|---|
| `OCR_TESSDATA` | `C:/Program Files/Tesseract-OCR/tessdata` | Dossier de `eng.traineddata` |
| `OCR_PADDLE_DOSSIER` | `./models` | Dossier des modèles ONNX |
| `OCR_PADDLE_COTEMAX` | `960` | Plus grand côté de l'image donnée à la détection |
| `OCR_LANGUE` | `eng` | Langue Tesseract |
| `OCR_BUDGET_MS` | `6000` | Temps maximum de lecture d'une carte |
| `OCR_LECTURES_SIMULTANEES` | `4` | Lectures en parallèle avant de répondre 503 |
| `OCR_MAX_FILE_SIZE` | `10MB` | Taille maximum du fichier |
| `SERVER_PORT` | `8087` | Port HTTP |

## Tests

```
mvn clean package
```

Les tests utilisent uniquement des images générées et des données fictives. Les tests qui ont besoin de Tesseract ou des modèles PaddleOCR sont ignorés si ceux-ci ne sont pas installés (`OCR_TESSDATA`, `OCR_PADDLE_DOSSIER`).

## Données

N'utilisez que des cartes fictives ou votre propre CIN. Aucune image de CIN ne doit être commitée ni envoyée à un service externe.
