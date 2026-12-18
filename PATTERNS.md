# Σχεδιαστικά μοτίβα – πού και γιατί (TUC Lines, Ομάδα 59)

Κάθε σημείο εφαρμογής μοτίβου στον κώδικα έχει σχόλιο `[PATTERN: …]` (`grep -rn "\[PATTERN" src`).
Οι ενότητες 1–4 ακολουθούν το έγγραφο `design_pattern_mapping_tuc_lines_59.md` της ομάδας. Οι ενότητες 5–11
καλύπτουν τα υπόλοιπα μοτίβα που ζητά η εκφώνηση της Φάσης ΙΙΙ (Builder, Prototype, DAO, Strategy,
Chain of Responsibility, Observer, MVC).

Για κάθε μοτίβο: **(α)** το πρόβλημα, **(β)** οι κλάσεις, **(γ)** τι θα άλλαζε χωρίς αυτό.

---

## 1. State (Behavioural) – κύκλος ζωής Δρομολογίου και Κράτησης *(από το mapping)*

**(α)** Το `Trip` και το `Booking` αλλάζουν συμπεριφορά ανάλογα με την κατάστασή τους. Για παράδειγμα, δεν γίνεται
check-in σε `SCHEDULED`/`CANCELLED`, οι πωλήσεις κλείνουν 15' πριν την *πραγματική* αναχώρηση και ένα `COMPLETED`
δρομολόγιο δεν ξανανοίγει.

**(β)**
| Ρόλος | Κλάσεις |
|---|---|
| Context | `model/Trip`, `model/Booking` (`currentState`, `changeState`, `openCheckIn()`, `closeCheckIn()`, `applyWeatherDelay()`, `cancelTrip()`, `depart()`, `complete()` / `confirmPayment()`, `expire()`, `checkIn()`, `cancel()`, `markNoShow()`) |
| State | `model/state/TripState`, `model/state/BookingState` (η προεπιλογή κάθε μετάβασης είναι «μη επιτρεπτή») |
| ConcreteStates | `ScheduledState`, `CheckInOpenState`, `CheckInClosedState`, `DelayedState`, `DepartedState`, `CompletedTripState`, `CancelledTripState` · `PendingPaymentState`, `ConfirmedState`, `CheckedInState`, `CompletedBookingState`, `CancelledBookingState`, `ExpiredState`, `NoShowState` |

Οι υποκλάσεις δεν έχουν γνωρίσματα. Κάθε μία έχει ένα μοναδικό `INSTANCE`, που το μοιράζονται όλα τα αντικείμενα
(όπως ορίζει το mapping). Δύο ονόματα πήραν κατάληξη (`CompletedTripState`/`CompletedBookingState`,
`CancelledTripState`/`CancelledBookingState`), γιατί η Java δεν επιτρέπει δύο κλάσεις με το ίδιο όνομα στο ίδιο
πακέτο. Η αποθήκευση γίνεται ως όνομα enum (`TripStatus`/`BookingStatus`) και η ανάκτηση με `TripStates.of()` /
`BookingStates.of()`.

**(γ)** Κάθε μέθοδος του `TripOperationsService`, του `CheckInController` και του `CancellationController` θα είχε
`switch (status)` με διάσπαρτους κανόνες. Μια νέα κατάσταση (π.χ. «Σε επιβίβαση») θα άλλαζε όλα αυτά τα σημεία, ενώ
τώρα χρειάζεται μία νέα κλάση.

## 2. Object Adapter (Structural) – εξωτερικές υπηρεσίες *(από το mapping)*

**(α)** Οι υπηρεσίες καιρού, πρακτορείων, πληρωμών και ειδοποιήσεων έχουν ασύμβατες διεπαφές:
- MeteoSub: JSON, snake_case.
- ΕΜΥ: XML με ελληνικές ετικέτες και ώρες `dd/MM/yyyy HH:mm`.
- Agency Service: camelCase.
- PelagosPay: JSON snake_case, ποσά σε λεπτά, Idempotency-Key, απόρριψη με HTTP 402.
- ErmisGate: XML με ελληνικές ετικέτες, ποσά «125,50», monadikos_kodikos, σφάλματα με HTTP 200 + `SFALMA`, IRIS με polling.

Η ΜΛΑ-09 ζητά 0 αλλαγές στην επιχειρησιακή λογική όταν αλλάζει πάροχος.

**(β)**
| Target | Adapter | Adaptee |
|---|---|---|
| `IWeatherService` | `MeteoSubWeatherAdapter`, `EmyWeatherAdapter` | `MockServerClient` (μέσω `MockGateway`) |
| `IAgencyService` | `AgencyServiceAdapter` | `MockServerClient` (μέσω `MockGateway`) |
| `IPaymentGateway` | `PelagosPayAdapter`, `ErmisGateAdapter` | `MockServerClient` (μέσω `MockGateway`) |
| `INotificationGateway` | `EmailSmsGatewayAdapter` | `external/ExternalMessagingAPI` |

Clients: `SimulationEngine`, `WeatherMonitorController`, `PaymentController`, `ProfileController`,
`NotificationController`.

Το `IPaymentGateway` (charge/status/find/refund/tokenize, αποτέλεσμα `PaymentResult`: APPROVED/PENDING/DECLINED/UNKNOWN)
κρύβει όλες τις διαφορές των δύο παρόχων. Ο `PaymentController` δεν ξέρει αν μιλά JSON ή XML, ούτε αν η απόρριψη
ήρθε ως HTTP 402 ή ως `katastasi="APORRIFTHIKE"`.

Το `MockGateway` είναι το **μόνο** σημείο που χρησιμοποιεί τον `MockServerClient`, όπως ζητά ο οδηγός των
υπηρεσιών. Εκεί βρίσκονται οι επαναλήψεις για 5xx/timeout και ο έλεγχος του σώματος μέσα στην επανάληψη.
Απόκλιση από το mapping: το `IWeatherService` έχει `fetchBulletins(from, to)` αντί για `fetchWeatherReport(portCode)`,
γιατί οι πραγματικοί πάροχοι επιστρέφουν τα δελτία όλων των λιμανιών ανά διάστημα (from, to].

**(γ)** Η αλλαγή από MeteoSub σε ΕΜΥ θα άλλαζε τον κώδικα της πολιτικής καιρού. Τώρα είναι μία ρύθμιση στις
«Παράμετροι», μέσω του `WeatherServiceFactory`.

## 3. Singleton (Creational) *(από το mapping)*

**(α)** Το σύστημα πρέπει να έχει ακριβώς **ένα** ρολόι, που κρατά την εικονική ώρα της προσομοίωσης. Με δύο
ρολόγια, οι λήξεις κρατήσεων και οι καταστάσεις δρομολογίων θα διαφωνούσαν μεταξύ τους. Επίσης χρειάζεται **ένα**
σύνολο πολιτικών της εταιρείας: όριο ασφαλείας λιμένα, όρια Bft, μέγιστη αναμονή, προτεραιότητα πρακτορείων, τέλος
υπηρεσίας.

**(β)**
- `sim/SimulationEngine`: `private static final instance`, ιδιωτικός κατασκευαστής, `getInstance()`, `start/pause/resume/stop/executeHourlyStep`. Υλοποιεί το `TimeSource` που χρησιμοποιούν όλοι οι controllers.
- `config/CompanyConfig`: `getInstance()`, αποθήκευση στο `data/store/config.json`.

**(γ)** Κάθε controller θα είχε δικό του αντίγραφο ρυθμίσεων ή δικό του `LocalDateTime.now()`. Μια αλλαγή ορίου από
τον διαχειριστή δεν θα έφτανε σε όλους, και η προσομοίωση δεν θα μπορούσε να «μετακινήσει» τον χρόνο όλου του
συστήματος.

## 4. Factory Method (Creational) *(από το mapping)*

**(α)** Η έκδοση εισιτηρίων και η επιλογή παρόχου πληρωμής χρειάζονται διαφορετικούς concrete τύπους, χωρίς ο
controller να δένεται με αυτούς:
- εισιτήρια επιβάτη/οχήματος, ή θέσεις «κράτησης» πρακτορείου που συμπληρώνονται αργότερα,
- πάροχος πληρωμής: PelagosPay ή ErmisGate για κάρτα (ρύθμιση διαχειριστή), ErmisGate για IRIS, PelagosPay για
  αποθηκευμένη κάρτα (token), ή ο πάροχος της αρχικής χρέωσης για μια επιστροφή.

**(β)**
- `service/TicketFactory`: `createPassengerTicket`, `createVehicleTicket`, `createPlaceholder`. Product: `Ticket` → `PassengerTicket`/`VehicleTicket`.
- `integration/PaymentAdapterFactory`: `forPayment(details)`, `getAdapter(provider)`, `register(provider, creator)`. Product: `IPaymentGateway` → `PelagosPayAdapter`/`ErmisGateAdapter`/`WalletPaymentGateway`.
  Το πορτοφόλι πελάτη (FR-CANC-07) προστέθηκε ακριβώς έτσι: μία νέα κλάση (`WalletPaymentGateway`) και ένα `register("WALLET", …)` στο `AppServices`, χωρίς καμία αλλαγή στον `PaymentController`. Οι αυτόματοι έλεγχοι κάνουν `register` ένα `FakePaymentGateway`, χωρίς αλλαγή στον κώδικα.

**(γ)** Ο `BookingController` και ο `AgencyRequestProcessor` θα αριθμοδοτούσαν και θα αρχικοποιούσαν εισιτήρια ο
καθένας με δικό του τρόπο. Ένας νέος πάροχος (π.χ. PayPal) θα άλλαζε `if/else` στον `PaymentController` και στις
επιστροφές, ενώ τώρα χρειάζεται μία νέα κλάση και ένα `register("PAYPAL", …)`.

## 5. Builder (Creational)

**(α)** Η κράτηση της φόρμας UC-04/05 χτίζεται σταδιακά: επιβάτες, θέσεις, εκπτώσεις, οχήματα, promo. Πρέπει να
ικανοποιεί *ταυτόχρονα* πολλούς κανόνες πριν υπάρξει:
- 1–9 επιβάτες,
- ενήλικος οδηγός για κάθε όχημα,
- δικαιολογητικά εκπτώσεων,
- ηλικίες βρεφών/παιδιών,
- ένας συνοδός ανά ΑμεΑ.

**(β)** `service/BookingBuilder` (`trip()`, `customer()`, `addPassenger()`, `addVehicle()`, `promo()`, `build()`).
Τον χρησιμοποιεί ο `BookingController.reserve(customerId, tripId, form -> …)`.

**(γ)** Ένας κατασκευαστής `Booking` με πολλές παραμέτρους, ή μια `Booking` που γεμίζει με setters, θα επέτρεπε
μισοφτιαγμένες ή άκυρες κρατήσεις, και οι έλεγχοι θα επαναλαμβάνονταν σε GUI και service.

## 6. Prototype (Creational)

**(α)** Η μαζική παραγωγή δρομολογίων από πρότυπα (FR-ADM-03) δημιουργεί εκατοντάδες `Trip` με ίδια χωρητικότητα
και ίδιο χάρτη θέσεων/καμπινών. Μόνο η ημερομηνία και το id διαφέρουν.

**(β)** `model/Trip.copy()` (Cloneable, βαθύ αντίγραφο των χαρτών αποθέματος). Client:
`AdminController.generateTrips()`, που φτιάχνει **ένα** πρωτότυπο ανά πρότυπο και κλωνοποιεί.

**(γ)** Για κάθε ημερομηνία θα ξαναχτιζόταν ολόκληρο το δρομολόγιο από το πλοίο (χωρητικότητες ανά κατηγορία, λίστα
μονάδων), και η λογική αρχικοποίησης θα επαναλαμβανόταν σε κάθε σημείο που φτιάχνει δρομολόγια.

## 7. Data Access Object (Structural)

**(α)** Η αποθήκευση γίνεται σε αρχεία JSON. Οι controllers δεν πρέπει να ξέρουν μορφή, αρχεία ή ατομική εγγραφή.
Το καθολικό και οι ειδοποιήσεις δεν πρέπει να διαγράφονται ποτέ (ΜΛΑ-06).

**(β)**
- `dao/Dao<T>` (interface), `dao/JsonFileDao<T>` (υλοποίηση: ατομική εγγραφή με tmp + move).
- `TripDao`, `BookingDao`, `CustomerDao` (ερωτήματα πεδίου).
- `AppendOnlyDao` (απαγορεύει delete/update).
- `Codecs`.
- `DataStore`: μονάδα εργασίας με κλείδωμα, commit και rollback.

**(γ)** Το JSON parsing και η εγγραφή αρχείων θα βρίσκονταν μέσα στους controllers. Μια μετάβαση σε CSV ή βάση
δεδομένων θα άλλαζε όλη την επιχειρησιακή λογική.

## 8. Strategy (Behavioural)

**(α)** Η εκφώνηση ζητά οι πολιτικές να «αλλάζουν χωρίς τροποποίηση του υπόλοιπου συστήματος».

**(β)**
| Πολιτική | Interface | Στρατηγικές | Client |
|---|---|---|---|
| Επιστροφές (BR-07) | `RefundPolicy` | `StandardRefundPolicy`, `FlexibleRefundPolicy` | `CancellationController` |
| Καιρός (BR-09) | `WeatherPolicy` | `DelayThenCancelWeatherPolicy`, `StrictCancelWeatherPolicy` | `WeatherMonitorController` |
| Προτεραιότητα πρακτορείων (BR-08) | `AgencyPriorityPolicy` | `FIFO`, `MAJOR_AGENCIES_FIRST`, `NEAREST_DEPARTURE_FIRST` | `AgencyRequestProcessor` |

Η επιλογή γίνεται από τις «Παράμετροι» (`Policies` + `CompanyConfig`).

**(γ)** Κάθε αλλαγή πολιτικής (π.χ. «απαγορευτικό → πάντα ακύρωση») θα άλλαζε τον κώδικα των controllers με νέα
`if`.

## 9. Chain of Responsibility (Behavioural)

**(α)** Κάθε αίτημα πρακτορείου πρέπει να περάσει πολλούς, διαφορετικούς ανά τύπο ελέγχους. Κάθε αίτημα παίρνει
ακριβώς ένα αποτέλεσμα με σαφή λόγο απόρριψης και δεν προκαλεί ποτέ crash.

**(β)** `service/chain/AgencyRequestHandler` (Handler, `linkWith`, `handle`, `check`). Οι ConcreteHandlers είναι στο
`Handlers.*` και στα `IssueData`, `CancelSelection`. Οι αλυσίδες ανά τύπο συναρμολογούνται στον
`AgencyRequestProcessor`:

| Τύπος | Αλυσίδα |
|---|---|
| RESERVE | `KnownAgency → SailingAvailable → ReservationContent → Availability` |
| ISSUE | `KnownAgency → BookingRef → HoldStillValid → IssueData → CreditLimit` |
| CANCEL | `KnownAgency → BookingRef → CancelSelection` |
| SETTLEMENT | `KnownAgency → SettlementContent` |

**(γ)** Μία μεγάλη μέθοδος με εμφωλευμένα `if` ανά τύπο. Ένας νέος κανόνας (π.χ. «όχι δεσμεύσεις για ακυρωμένο
δρομολόγιο») θα την άλλαζε, ενώ τώρα προστίθεται ως νέος κρίκος.

## 10. Observer (Behavioural)

**(α)** Σε κάθε αλλαγή κατάστασης πολλοί πρέπει να αντιδράσουν:
- ειδοποιήσεις επιβατών/πρακτορείων/διαχειριστή,
- δήλωση πώλησης στο Agency Service,
- ανανέωση οθονών,
- log προσομοίωσης.

Αυτό ισχύει και όταν η αλλαγή έρχεται από το νήμα της προσομοίωσης.

**(β)**
- Subject: `event/EventBus`.
- Observer: `event/DomainEventListener`.
- ConcreteObservers: `NotificationController`, `SalesEventRecorder`, `MainFrame` (ανανέωση), `SimulationTab` (log).
- Γεγονότα: `DomainEvent`.

**(γ)** Το `TripOperationsService` θα καλούσε απευθείας ειδοποιήσεις, δηλώσεις πωλήσεων και GUI, και θα εξαρτιόταν
από το Swing. Ένα νέο κανάλι ή μια νέα οθόνη θα άλλαζε την επιχειρησιακή λογική.

## 11. Model-View-Controller (Architectural)

- **Model:** `model.*` (οντότητες + State) και `dao.*`.
- **Controller:** `service.*` (`BookingController`, `CancellationController`, `CheckInController`, `ProfileController`, `AdminController`, `AuthController`, …), χωρίς καμία εξάρτηση από Swing.
- **View:** `ui.*` (`MainFrame`, `SearchPanel`, `BookingDialog`, `PaymentDialog`, `MyBookingsPanel`, `ClerkView`, `AdminView`, …). Οι οθόνες καλούν μόνο controllers και ανανεώνονται ως Observers.

Απόδειξη της αποσύζευξης: ο `SelfTest` εκτελεί όλα τα σενάρια χωρίς GUI.
