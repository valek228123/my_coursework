package by.bsuir.contracts.client;

import by.bsuir.contracts.client.net.TcpJsonClient;
import by.bsuir.contracts.common.ActionType;
import by.bsuir.contracts.common.ContractStatus;
import by.bsuir.contracts.common.Role;
import by.bsuir.contracts.common.json.JsonUtil;
import by.bsuir.contracts.common.protocol.ApiRequest;
import by.bsuir.contracts.common.protocol.ApiResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Клиент JavaFX: автоподключение к серверу, окно входа/регистрации, затем основное окно.
 */
public class ContractsClientApp extends Application {

    private static final String DEFAULT_HOST = "127.0.0.1";
    private static final int DEFAULT_PORT = 9000;

    private final ExecutorService ioPool = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "tcp-io");
        t.setDaemon(true);
        return t;
    });

    private TcpJsonClient client;
    private String sessionToken;
    private Role role;

    private Stage primaryStage;
    private static final String THEME_CSS = "/by/bsuir/contracts/client/theme.css";

    // main ui
    private TableView<ContractRow> contractTable;
    private ComboBox<ContractStatus> statusFilter;
    private DatePicker endFrom;
    private DatePicker endTo;
    private TextField searchField;

    private TableView<UserRow> usersTable;

    @Override
    public void start(Stage stage) {
        this.primaryStage = stage;
        stage.setTitle("Учёт договоров и контрактов");

        showAuthScene();
        stage.show();

        // автоподключение
        connectAsync();
    }

    private void connectAsync() {
        CompletableFuture.runAsync(() -> {
            try {
                client = new TcpJsonClient(DEFAULT_HOST, DEFAULT_PORT);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }, ioPool).whenComplete((v, err) -> Platform.runLater(() -> {
            if (err != null) {
                Throwable c = err.getCause() != null ? err.getCause() : err;
                alert(Alert.AlertType.ERROR, "Подключение", "Не удалось подключиться к серверу: " + c.getMessage());
            }
        }));
    }

    private void showAuthScene() {
        Label state = new Label("Подключение к серверу " + DEFAULT_HOST + ":" + DEFAULT_PORT + " …");

        TextField loginUser = new TextField();
        PasswordField loginPass = new PasswordField();
        Button loginBtn = new Button("Войти");
        loginBtn.setDisable(true);

        TextField regUser = new TextField();
        PasswordField regPass = new PasswordField();
        PasswordField regPassConfirm = new PasswordField();
        Button regBtn = new Button("Зарегистрироваться");
        regBtn.setDisable(true);

        // периодически включаем кнопки, когда client != null
        CompletableFuture.runAsync(() -> {
            while (client == null) {
                try {
                    Thread.sleep(100);
                } catch (InterruptedException ignored) {
                    return;
                }
            }
        }, ioPool).whenComplete((v, err) -> Platform.runLater(() -> {
            state.setText("Подключено. Войдите или зарегистрируйтесь.");
            loginBtn.setDisable(false);
            regBtn.setDisable(false);
        }));

        loginBtn.setOnAction(e -> {
            ObjectNode body = JsonUtil.mapper().createObjectNode();
            body.put("username", loginUser.getText().trim());
            body.put("password", loginPass.getText());
            ApiRequest req = new ApiRequest(rid(), ActionType.LOGIN, null, body);
            runAsync(() -> client.transact(req), resp -> {
                if (!resp.ok()) {
                    alert(Alert.AlertType.ERROR, "Вход", resp.errorMessage());
                    return;
                }
                sessionToken = resp.body().get("token").asText();
                role = Role.valueOf(resp.body().get("role").asText());
                showMainScene();
            }, ex -> alert(Alert.AlertType.ERROR, "Вход", ex.getMessage()));
        });

        TabPane tabs = new TabPane();
        Tab loginTab = new Tab("Вход", formGrid(
                new Label("Логин:"), loginUser,
                new Label("Пароль:"), loginPass,
                new Label(""), loginBtn
        ));
        Tab registerTab = new Tab("Регистрация", formGrid(
                new Label("Логин:"), regUser,
                new Label("Пароль:"), regPass,
                new Label("Подтверждение пароля:"), regPassConfirm,
                new Label(""), regBtn
        ));
        tabs.getTabs().add(loginTab);
        tabs.getTabs().add(registerTab);
        tabs.getTabs().forEach(t -> t.setClosable(false));

        regBtn.setOnAction(e -> {
            String loginErr = validateUsernameForUi(regUser.getText());
            if (loginErr != null) {
                alert(Alert.AlertType.WARNING, "Регистрация", loginErr);
                return;
            }
            if (!Objects.equals(regPass.getText(), regPassConfirm.getText())) {
                alert(Alert.AlertType.WARNING, "Регистрация", "Пароль и подтверждение пароля не совпадают.");
                return;
            }
            String passErr = validatePasswordForUi(regPass.getText());
            if (passErr != null) {
                alert(Alert.AlertType.WARNING, "Регистрация", passErr);
                return;
            }
            ObjectNode body = JsonUtil.mapper().createObjectNode();
            body.put("username", regUser.getText().trim());
            body.put("password", regPass.getText());
            ApiRequest req = new ApiRequest(rid(), ActionType.REGISTER, null, body);
            runAsync(() -> client.transact(req), resp -> {
                if (!resp.ok()) {
                    alert(Alert.AlertType.ERROR, "Регистрация", resp.errorMessage());
                    return;
                }
                alert(Alert.AlertType.INFORMATION, "Регистрация", "Пользователь создан. Теперь войдите.");
                loginUser.setText(regUser.getText().trim());
                loginPass.clear();
                regPass.clear();
                regPassConfirm.clear();
                tabs.getSelectionModel().select(loginTab);
                loginUser.requestFocus();
            }, ex -> alert(Alert.AlertType.ERROR, "Регистрация", ex.getMessage()));
        });

        VBox root = new VBox(10, state, tabs);
        root.setPadding(new Insets(12));
        Scene scene = new Scene(root, 520, 340);
        applyTheme(scene);
        primaryStage.setScene(scene);
    }

    private void showMainScene() {
        contractTable = new TableView<>();
        contractTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        TableColumn<ContractRow, String> cNum = new TableColumn<>("Номер");
        cNum.setCellValueFactory(d -> d.getValue().number);
        TableColumn<ContractRow, String> cTitle = new TableColumn<>("Название");
        cTitle.setCellValueFactory(d -> d.getValue().title);
        TableColumn<ContractRow, LocalDate> cEnd = new TableColumn<>("Окончание");
        cEnd.setCellValueFactory(d -> d.getValue().endDate);
        TableColumn<ContractRow, ContractStatus> cStatus = new TableColumn<>("Статус");
        cStatus.setCellValueFactory(d -> d.getValue().status);
        cStatus.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(ContractStatus item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? "" : statusToRu(item));
            }
        });
        contractTable.getColumns().addAll(cNum, cTitle, cEnd, cStatus);
        if (role == Role.ADMIN) {
            TableColumn<ContractRow, String> cOwner = new TableColumn<>("Пользователь");
            cOwner.setCellValueFactory(d -> d.getValue().ownerUsername);
            contractTable.getColumns().add(cOwner);
        }

        Button logout = new Button("Выйти");
        logout.setOnAction(e -> {
            sessionToken = null;
            role = null;
            showAuthScene();
        });

        Button create = new Button("Создать");
        Button edit = new Button("Редактировать");
        Button del = new Button("Удалить");
        del.setDisable(role != Role.ADMIN);

        create.setOnAction(e -> openContractDialog(null));
        edit.setOnAction(e -> {
            ContractRow row = contractTable.getSelectionModel().getSelectedItem();
            if (row != null) {
                openContractDialog(row);
            }
        });
        del.setOnAction(e -> {
            ContractRow row = contractTable.getSelectionModel().getSelectedItem();
            if (row == null) return;
            if (!confirm("Удалить договор " + row.number.get() + "?")) return;
            ObjectNode body = JsonUtil.mapper().createObjectNode();
            body.put("contractId", Long.parseLong(row.id.get()));
            runAsync(() -> client.transact(req(ActionType.CONTRACT_DELETE, body)), resp -> {
                if (!resp.ok()) {
                    alert(Alert.AlertType.ERROR, "Удаление", resp.errorMessage());
                } else {
                    refreshContracts();
                }
            }, ex -> alert(Alert.AlertType.ERROR, "Удаление", ex.getMessage()));
        });

        // фильтры и поиск
        searchField = new TextField();
        searchField.setPromptText("Поиск по названию…");
        Button searchBtn = new Button("Найти");
        searchBtn.setOnAction(e -> searchContracts());

        statusFilter = new ComboBox<>();
        statusFilter.getItems().add(null);
        statusFilter.getItems().addAll(ContractStatus.values());
        statusFilter.setPromptText("Статус");
        statusFilter.setConverter(contractStatusStringConverter());

        endFrom = new DatePicker();
        endTo = new DatePicker();
        Button filterBtn = new Button("Фильтр");
        filterBtn.setOnAction(e -> filterContracts());

        Button soonBtn = new Button("Истекают ≤ 3 дня");
        soonBtn.setOnAction(e -> expiringSoon());
        Button overdueBtn = new Button("Просроченные");
        overdueBtn.setOnAction(e -> overdue());

        Button resetBtn = new Button("Сброс");
        resetBtn.setOnAction(e -> {
            searchField.clear();
            statusFilter.setValue(null);
            endFrom.setValue(null);
            endTo.setValue(null);
            refreshContracts();
        });

        HBox top = new HBox(8,
                logout,
                create, edit, del,
                new Separator(),
                searchField, searchBtn,
                new Separator(),
                new Label("Окончание:"), endFrom, new Label("—"), endTo,
                statusFilter, overdueBtn,
                soonBtn, filterBtn,
                resetBtn
        );
        top.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(searchField, Priority.ALWAYS);
        top.setPadding(new Insets(8));

        BorderPane contractsPane = new BorderPane();
        contractsPane.setTop(top);
        contractsPane.setCenter(contractTable);

        Tab contractsTab = new Tab("Договоры", contractsPane);
        contractsTab.setClosable(false);

        TabPane tabs = new TabPane(contractsTab);

        if (role == Role.ADMIN) {
            usersTable = new TableView<>();
            usersTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
            TableColumn<UserRow, String> uId = new TableColumn<>("ID");
            uId.setCellValueFactory(d -> d.getValue().id);
            TableColumn<UserRow, String> uName = new TableColumn<>("Логин");
            uName.setCellValueFactory(d -> d.getValue().username);
            TableColumn<UserRow, String> uRole = new TableColumn<>("Роль");
            uRole.setCellValueFactory(d -> d.getValue().role);
            TableColumn<UserRow, String> uActive = new TableColumn<>("Активен");
            uActive.setCellValueFactory(d -> d.getValue().activeLabel);
            usersTable.getColumns().addAll(uId, uName, uRole, uActive);
            Button usersRefresh = new Button("Обновить");
            Button userCreate = new Button("Создать пользователя…");
            Button userDelete = new Button("Удалить выбранного");

            usersRefresh.setOnAction(e -> refreshUsers());
            userCreate.setOnAction(e -> openUserCreateDialog());
            userDelete.setOnAction(e -> {
                UserRow sel = usersTable.getSelectionModel().getSelectedItem();
                if (sel == null) return;
                long id = Long.parseLong(sel.id.get());
                String username = sel.username.get();
                if (id <= 0) return;
                if (!confirm("Удалить пользователя " + username + "?")) return;
                sendUserDeleteRequest(id, username, null);
            });

            VBox userPane = new VBox(8,
                    new HBox(8, usersRefresh, userCreate, userDelete),
                    usersTable
            );
            userPane.setPadding(new Insets(8));
            Tab usersTab = new Tab("Пользователи", userPane);
            usersTab.setClosable(false);
            tabs.getTabs().add(usersTab);

            Tab reportsTab = createReportsTab();
            reportsTab.setClosable(false);
            tabs.getTabs().add(reportsTab);
        }

        VBox root = new VBox(tabs);
        Scene scene = new Scene(root, 1100, 640);
        applyTheme(scene);
        primaryStage.setScene(scene);

        refreshContracts();
        if (role == Role.ADMIN) {
            refreshUsers();
        }
    }

    private void refreshContracts() {
        runAsync(() -> client.transact(req(ActionType.CONTRACT_LIST, JsonUtil.mapper().createObjectNode())), resp -> {
            if (!resp.ok()) {
                alert(Alert.AlertType.ERROR, "Договоры", resp.errorMessage());
                return;
            }
            contractTable.setItems(FXCollections.observableArrayList(parseContracts(resp.body())));
        }, ex -> alert(Alert.AlertType.ERROR, "Договоры", ex.getMessage()));
    }

    private void searchContracts() {
        String q = searchField.getText() == null ? "" : searchField.getText().trim();
        ObjectNode body = JsonUtil.mapper().createObjectNode();
        body.put("query", q);
        runAsync(() -> client.transact(req(ActionType.CONTRACT_SEARCH_BY_TITLE, body)), resp -> {
            if (!resp.ok()) {
                alert(Alert.AlertType.ERROR, "Поиск", resp.errorMessage());
                return;
            }
            contractTable.setItems(FXCollections.observableArrayList(parseContracts(resp.body())));
        }, ex -> alert(Alert.AlertType.ERROR, "Поиск", ex.getMessage()));
    }

    private void filterContracts() {
        ObjectNode body = JsonUtil.mapper().createObjectNode();
        if (statusFilter.getValue() != null) {
            body.put("status", statusFilter.getValue().name());
        }
        if (endFrom.getValue() != null) {
            body.put("endDateFrom", endFrom.getValue().toString());
        }
        if (endTo.getValue() != null) {
            body.put("endDateTo", endTo.getValue().toString());
        }
        runAsync(() -> client.transact(req(ActionType.CONTRACT_FILTER, body)), resp -> {
            if (!resp.ok()) {
                alert(Alert.AlertType.ERROR, "Фильтр", resp.errorMessage());
                return;
            }
            contractTable.setItems(FXCollections.observableArrayList(parseContracts(resp.body())));
        }, ex -> alert(Alert.AlertType.ERROR, "Фильтр", ex.getMessage()));
    }

    private void expiringSoon() {
        runAsync(() -> client.transact(req(ActionType.CONTRACT_EXPIRING_SOON, JsonUtil.mapper().createObjectNode())), resp -> {
            if (!resp.ok()) {
                alert(Alert.AlertType.ERROR, "Истекают", resp.errorMessage());
                return;
            }
            contractTable.setItems(FXCollections.observableArrayList(parseContracts(resp.body())));
        }, ex -> alert(Alert.AlertType.ERROR, "Истекают", ex.getMessage()));
    }

    private void overdue() {
        runAsync(() -> client.transact(req(ActionType.CONTRACT_OVERDUE, JsonUtil.mapper().createObjectNode())), resp -> {
            if (!resp.ok()) {
                alert(Alert.AlertType.ERROR, "Просроченные", resp.errorMessage());
                return;
            }
            contractTable.setItems(FXCollections.observableArrayList(parseContracts(resp.body())));
        }, ex -> alert(Alert.AlertType.ERROR, "Просроченные", ex.getMessage()));
    }

    private void refreshUsers() {
        runAsync(() -> client.transact(req(ActionType.USER_LIST, JsonUtil.mapper().createObjectNode())), resp -> {
            if (!resp.ok()) {
                alert(Alert.AlertType.ERROR, "Пользователи", resp.errorMessage());
                return;
            }
            var rows = FXCollections.<UserRow>observableArrayList();
            for (JsonNode n : resp.body().withArray("items")) {
                rows.add(new UserRow(
                        String.valueOf(n.path("id").asLong()),
                        n.path("username").asText(),
                        roleToRu(n.path("role").asText()),
                        n.path("active").asBoolean(true)
                ));
            }
            usersTable.setItems(rows);
        }, ex -> alert(Alert.AlertType.ERROR, "Пользователи", ex.getMessage()));
    }

    private void openUserCreateDialog() {
        Dialog<UserCreateModel> dlg = new Dialog<>();
        dlg.setTitle("Создать пользователя");
        dlg.initOwner(primaryStage);
        dlg.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        TextField u = new TextField();
        PasswordField p = new PasswordField();
        PasswordField p2 = new PasswordField();
        ComboBox<Role> r = new ComboBox<>(FXCollections.observableArrayList(Role.values()));
        r.setValue(Role.MANAGER);
        r.setConverter(roleStringConverter());

        GridPane g = new GridPane();
        g.setHgap(8);
        g.setVgap(8);
        g.addRow(0, new Label("Логин"), u);
        g.addRow(1, new Label("Пароль"), p);
        g.addRow(2, new Label("Подтверждение пароля"), p2);
        g.addRow(3, new Label("Роль"), r);
        dlg.getDialogPane().setContent(g);

        dlg.setResultConverter(bt -> {
            if (bt == ButtonType.OK) {
                return new UserCreateModel(u.getText(), p.getText(), p2.getText(), r.getValue());
            }
            return null;
        });

        dlg.showAndWait().ifPresent(m -> {
            String loginErr = validateUsernameForUi(m.username);
            if (loginErr != null) {
                alert(Alert.AlertType.WARNING, "Пользователи", loginErr);
                return;
            }
            if (!Objects.equals(m.password, m.passwordConfirm)) {
                alert(Alert.AlertType.WARNING, "Пользователи", "Пароль и подтверждение пароля не совпадают.");
                return;
            }
            String passErr = validatePasswordForUi(m.password);
            if (passErr != null) {
                alert(Alert.AlertType.WARNING, "Пользователи", passErr);
                return;
            }
            ObjectNode body = JsonUtil.mapper().createObjectNode();
            body.put("username", Objects.toString(m.username, "").trim());
            body.put("password", Objects.toString(m.password, ""));
            body.put("role", m.role.name());
            runAsync(() -> client.transact(req(ActionType.USER_CREATE, body)), resp -> {
                if (!resp.ok()) {
                    alert(Alert.AlertType.ERROR, "Пользователи", resp.errorMessage());
                } else {
                    refreshUsers();
                }
            }, ex -> alert(Alert.AlertType.ERROR, "Пользователи", ex.getMessage()));
        });
    }

    private void openContractDialog(ContractRow existing) {
        Dialog<ContractUpsertModel> dlg = new Dialog<>();
        dlg.setTitle(existing == null ? "Создать договор" : "Редактировать договор");
        dlg.initOwner(primaryStage);
        dlg.initModality(Modality.WINDOW_MODAL);
        dlg.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        TextField number = new TextField(existing != null ? existing.number.get() : "");
        TextField title = new TextField(existing != null ? existing.title.get() : "");
        DatePicker end = new DatePicker(existing != null ? existing.endDate.get() : LocalDate.now().plusDays(7));
        ComboBox<ContractStatus> st = new ComboBox<>(FXCollections.observableArrayList(ContractStatus.values()));
        st.setValue(existing != null ? existing.status.get() : ContractStatus.ACTIVE);
        st.setConverter(contractStatusStringConverter());

        GridPane g = new GridPane();
        g.setHgap(8);
        g.setVgap(8);
        g.addRow(0, new Label("Номер"), number);
        g.addRow(1, new Label("Название"), title);
        g.addRow(2, new Label("Окончание"), end);
        g.addRow(3, new Label("Статус"), st);
        dlg.getDialogPane().setContent(g);

        Button ok = (Button) dlg.getDialogPane().lookupButton(ButtonType.OK);
        ok.addEventFilter(javafx.event.ActionEvent.ACTION, ev -> {
            if (number.getText() == null || number.getText().trim().isEmpty()
                    || title.getText() == null || title.getText().trim().isEmpty()
                    || end.getValue() == null
                    || st.getValue() == null) {
                ev.consume();
                alert(Alert.AlertType.WARNING, "Договор", "Заполните номер, название, окончание и статус.");
                return;
            }
            if (existing == null && end.getValue().isBefore(LocalDate.now())) {
                ev.consume();
                alert(Alert.AlertType.WARNING, "Договор", "Для нового договора дата окончания не может быть раньше сегодняшней.");
            }
        });

        dlg.setResultConverter(bt -> {
            if (bt == ButtonType.OK) {
                return new ContractUpsertModel(existing != null ? Long.valueOf(existing.id.get()) : null,
                        number.getText(), title.getText(), end.getValue(), st.getValue());
            }
            return null;
        });

        dlg.showAndWait().ifPresent(m -> {
            ObjectNode body = JsonUtil.mapper().createObjectNode();
            if (m.id != null) body.put("id", m.id);
            body.put("number", Objects.toString(m.number, "").trim());
            body.put("title", Objects.toString(m.title, "").trim());
            body.put("endDate", m.endDate != null ? m.endDate.toString() : "");
            body.put("status", m.status != null ? m.status.name() : ContractStatus.ACTIVE.name());
            ActionType a = existing == null ? ActionType.CONTRACT_CREATE : ActionType.CONTRACT_UPDATE;
            runAsync(() -> client.transact(req(a, body)), resp -> {
                if (!resp.ok()) {
                    alert(Alert.AlertType.ERROR, "Договор", resp.errorMessage());
                } else {
                    refreshContracts();
                }
            }, ex -> alert(Alert.AlertType.ERROR, "Договор", ex.getMessage()));
        });
    }

    private Tab createReportsTab() {
        DatePicker from = new DatePicker(LocalDate.now().minusMonths(1));
        DatePicker to = new DatePicker(LocalDate.now());
        TextArea preview = new TextArea();
        preview.setEditable(false);
        preview.setWrapText(true);
        preview.setPromptText("Здесь появится предварительный просмотр отчета...");
        Button build = new Button("Сформировать отчет");
        Button save = new Button("Сохранить в TXT...");
        save.setDisable(true);
        final String[] reportHolder = new String[1];

        build.setOnAction(e -> {
            if (from.getValue() == null || to.getValue() == null) {
                alert(Alert.AlertType.WARNING, "Отчеты", "Укажите обе даты периода.");
                return;
            }
            if (from.getValue().isAfter(to.getValue())) {
                alert(Alert.AlertType.WARNING, "Отчеты", "Дата начала не может быть позже даты окончания.");
                return;
            }
            ObjectNode body = JsonUtil.mapper().createObjectNode();
            body.put("endDateFrom", from.getValue().toString());
            body.put("endDateTo", to.getValue().toString());
            runAsync(() -> client.transact(req(ActionType.CONTRACT_FILTER, body)), resp -> {
                if (!resp.ok()) {
                    alert(Alert.AlertType.ERROR, "Отчеты", resp.errorMessage());
                    return;
                }
                List<ContractRow> rows = parseContracts(resp.body());
                if (rows.isEmpty()) {
                    preview.clear();
                    reportHolder[0] = null;
                    save.setDisable(true);
                    alert(Alert.AlertType.INFORMATION, "Отчеты", "За выбранный период договоры не найдены.");
                    return;
                }
                String report = buildReportText(rows, from.getValue(), to.getValue());
                preview.setText(report);
                reportHolder[0] = report;
                save.setDisable(false);
            }, ex -> alert(Alert.AlertType.ERROR, "Отчеты", ex.getMessage()));
        });

        save.setOnAction(e -> {
            if (reportHolder[0] == null || reportHolder[0].isBlank()) {
                alert(Alert.AlertType.WARNING, "Отчеты", "Сначала сформируйте отчет.");
                return;
            }
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Сохранить отчет");
            chooser.setInitialFileName("otchet_" + LocalDate.now());
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Текстовый файл (*.txt)", "*.txt"));
            var file = chooser.showSaveDialog(primaryStage);
            if (file == null) {
                return;
            }
            try {
                Path path = file.toPath();
                Files.writeString(path, reportHolder[0], StandardCharsets.UTF_8);
                alert(Alert.AlertType.INFORMATION, "Отчеты", "Отчет сохранен:\n" + path);
            } catch (Exception ex) {
                alert(Alert.AlertType.ERROR, "Отчеты", "Не удалось сохранить отчет: " + ex.getMessage());
            }
        });

        HBox controls = new HBox(
                8,
                new Label("Период окончания:"),
                from,
                new Label("—"),
                to,
                build,
                save
        );
        controls.setAlignment(Pos.CENTER_LEFT);
        controls.setPadding(new Insets(8));

        BorderPane pane = new BorderPane();
        pane.setTop(controls);
        pane.setCenter(preview);
        BorderPane.setMargin(preview, new Insets(0, 8, 8, 8));
        return new Tab("Отчеты", pane);
    }

    private static VBox formGrid(Control l1, Control f1, Control l2, Control f2, Control l3, Control f3) {
        GridPane g = new GridPane();
        g.setHgap(8);
        g.setVgap(8);
        g.setPadding(new Insets(12));
        g.addRow(0, l1, f1);
        g.addRow(1, l2, f2);
        g.addRow(2, l3, f3);
        ColumnConstraints c1 = new ColumnConstraints();
        c1.setMinWidth(100);
        ColumnConstraints c2 = new ColumnConstraints();
        c2.setHgrow(Priority.ALWAYS);
        g.getColumnConstraints().addAll(c1, c2);
        return new VBox(g);
    }

    private static VBox formGrid(Control l1, Control f1, Control l2, Control f2, Control l3, Control f3, Control l4, Control f4) {
        GridPane g = new GridPane();
        g.setHgap(8);
        g.setVgap(8);
        g.setPadding(new Insets(12));
        g.addRow(0, l1, f1);
        g.addRow(1, l2, f2);
        g.addRow(2, l3, f3);
        g.addRow(3, l4, f4);
        ColumnConstraints c1 = new ColumnConstraints();
        c1.setMinWidth(140);
        ColumnConstraints c2 = new ColumnConstraints();
        c2.setHgrow(Priority.ALWAYS);
        g.getColumnConstraints().addAll(c1, c2);
        return new VBox(g);
    }

    private ApiRequest req(ActionType action, ObjectNode body) {
        return new ApiRequest(rid(), action, sessionToken, body);
    }

    private void applyTheme(Scene scene) {
        var css = ContractsClientApp.class.getResource(THEME_CSS);
        if (css != null) {
            scene.getStylesheets().add(css.toExternalForm());
        }
    }

    private static String rid() {
        return UUID.randomUUID().toString();
    }

    private void runAsync(IoSupplier<ApiResponse> call, UiConsumer<ApiResponse> onOk, UiConsumer<Throwable> onErr) {
        CompletableFuture.supplyAsync(() -> {
            try {
                return call.get();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }, ioPool).whenComplete((resp, err) -> Platform.runLater(() -> {
            if (err != null) {
                Throwable c = err.getCause() != null ? err.getCause() : err;
                onErr.accept(c);
            } else {
                onOk.accept(resp);
            }
        }));
    }

    private static void alert(Alert.AlertType type, String title, String msg) {
        Alert a = new Alert(type);
        a.setTitle(title);
        a.setHeaderText(null);
        a.setContentText(msg);
        a.showAndWait();
    }

    private static boolean confirm(String msg) {
        Alert a = new Alert(Alert.AlertType.CONFIRMATION);
        a.setTitle("Подтверждение");
        a.setHeaderText(null);
        a.setContentText(msg);
        return a.showAndWait().filter(b -> b == ButtonType.OK).isPresent();
    }

    private void sendUserDeleteRequest(long userId, String username, UserDeleteResolution resolution) {
        ObjectNode body = JsonUtil.mapper().createObjectNode();
        body.put("userId", userId);
        if (resolution != null) {
            if (resolution.deleteContracts) {
                body.put("deleteContracts", true);
            }
            if (resolution.transferToUserId != null) {
                body.put("transferToUserId", resolution.transferToUserId);
            }
        }
        runAsync(() -> client.transact(req(ActionType.USER_DELETE, body)), resp -> {
            if (!resp.ok()) {
                String msg = Objects.toString(resp.errorMessage(), "");
                if (msg.contains("Выберите действие:")) {
                    UserDeleteResolution selected = askUserDeleteResolution(userId, username);
                    if (selected != null) {
                        sendUserDeleteRequest(userId, username, selected);
                    }
                    return;
                }
                alert(Alert.AlertType.ERROR, "Пользователи", msg);
            } else {
                refreshUsers();
                refreshContracts();
            }
        }, ex -> alert(Alert.AlertType.ERROR, "Пользователи", ex.getMessage()));
    }

    private UserDeleteResolution askUserDeleteResolution(long userId, String username) {
        Alert a = new Alert(Alert.AlertType.CONFIRMATION);
        a.setTitle("Пользователи");
        a.setHeaderText("У пользователя есть договоры");
        String displayName = (username == null || username.isBlank()) ? ("id=" + userId) : username;
        a.setContentText("Выберите, что сделать с договорами пользователя " + displayName + ".");
        ButtonType withContracts = new ButtonType("Удалить с договорами");
        ButtonType transfer = new ButtonType("Переназначить договоры");
        a.getButtonTypes().setAll(withContracts, transfer, ButtonType.CANCEL);

        ButtonType chosen = a.showAndWait().orElse(ButtonType.CANCEL);
        if (chosen == withContracts) {
            return new UserDeleteResolution(true, null);
        }
        if (chosen == transfer) {
            Long targetId = askTransferTargetUserId(userId);
            if (targetId == null) {
                return null;
            }
            return new UserDeleteResolution(false, targetId);
        }
        return null;
    }

    private Long askTransferTargetUserId(long excludedUserId) {
        var candidates = FXCollections.<UserRow>observableArrayList();
        for (UserRow row : usersTable.getItems()) {
            long id = Long.parseLong(row.id.get());
            if (id > 0 && id != excludedUserId && row.active) {
                candidates.add(row);
            }
        }
        if (candidates.isEmpty()) {
            alert(Alert.AlertType.WARNING, "Пользователи", "Нет доступных пользователей для переназначения.");
            return null;
        }
        ChoiceDialog<UserRow> dlg = new ChoiceDialog<>(candidates.get(0), candidates);
        dlg.setTitle("Пользователи");
        dlg.setHeaderText("Кому переназначить договоры?");
        dlg.setContentText("Пользователь:");
        dlg.setResultConverter(bt -> {
            if (bt == ButtonType.OK) {
                return dlg.getSelectedItem();
            }
            return null;
        });
        return dlg.showAndWait()
                .map(r -> Long.parseLong(r.id.get()))
                .filter(id -> id > 0 && id != excludedUserId)
                .orElse(null);
    }

    private static String validatePasswordForUi(String password) {
        String pass = password == null ? "" : password;
        if (pass.length() < 8 || pass.length() > 72) {
            return "Пароль должен быть длиной от 8 до 72 символов.";
        }
        if (!pass.chars().anyMatch(Character::isUpperCase)) {
            return "Пароль должен содержать хотя бы одну заглавную букву.";
        }
        if (!pass.chars().anyMatch(Character::isLowerCase)) {
            return "Пароль должен содержать хотя бы одну строчную букву.";
        }
        if (!pass.chars().anyMatch(Character::isDigit)) {
            return "Пароль должен содержать хотя бы одну цифру.";
        }
        return null;
    }

    private static String validateUsernameForUi(String usernameRaw) {
        String username = usernameRaw == null ? "" : usernameRaw;
        if (username.isBlank()) {
            return "Логин обязателен.";
        }
        if (!username.equals(username.trim()) || username.chars().anyMatch(Character::isWhitespace)) {
            return "Логин не должен содержать пробелы в начале, конце или внутри.";
        }
        return null;
    }

    private static StringConverter<ContractStatus> contractStatusStringConverter() {
        return new StringConverter<>() {
            @Override
            public String toString(ContractStatus object) {
                return object == null ? "" : statusToRu(object);
            }

            @Override
            public ContractStatus fromString(String string) {
                return null;
            }
        };
    }

    private static StringConverter<Role> roleStringConverter() {
        return new StringConverter<>() {
            @Override
            public String toString(Role object) {
                return object == null ? "" : roleToRu(object.name());
            }

            @Override
            public Role fromString(String string) {
                return null;
            }
        };
    }

    private static String statusToRu(ContractStatus status) {
        return switch (status) {
            case ACTIVE -> "Активен";
            case COMPLETED -> "Завершен";
            case OVERDUE -> "Просрочен";
        };
    }

    private static String roleToRu(String role) {
        if (role == null) return "";
        return switch (role) {
            case "ADMIN" -> "Администратор";
            case "MANAGER" -> "Менеджер";
            default -> role;
        };
    }

    private static String buildReportText(List<ContractRow> rows, LocalDate from, LocalDate to) {
        StringBuilder sb = new StringBuilder();
        sb.append("ОТЧЕТ ПО ДОГОВОРАМ").append(System.lineSeparator());
        sb.append("Период окончания: ").append(from).append(" - ").append(to).append(System.lineSeparator());
        sb.append("Сформирован: ").append(LocalDate.now()).append(System.lineSeparator());
        sb.append("Количество договоров: ").append(rows.size()).append(System.lineSeparator());
        sb.append(System.lineSeparator());
        sb.append("--------------------------------------------------------------------------").append(System.lineSeparator());
        sb.append(String.format("%-5s | %-14s | %-22s | %-12s | %-12s | %-14s%n",
                "ID", "Номер", "Название", "Окончание", "Статус", "Пользователь"));
        sb.append("--------------------------------------------------------------------------").append(System.lineSeparator());
        for (ContractRow r : rows) {
            sb.append(String.format("%-5s | %-14s | %-22s | %-12s | %-12s | %-14s%n",
                    r.id.get(),
                    cut(r.number.get(), 14),
                    cut(r.title.get(), 22),
                    String.valueOf(r.endDate.get()),
                    statusToRu(r.status.get()),
                    cut(r.ownerUsername.get(), 14)));
        }
        return sb.toString();
    }

    private static String cut(String value, int len) {
        String v = Objects.toString(value, "");
        if (v.length() <= len) {
            return v;
        }
        return v.substring(0, Math.max(0, len - 1)) + "…";
    }

    private static List<ContractRow> parseContracts(JsonNode body) {
        var items = body.withArray("items");
        var out = new java.util.ArrayList<ContractRow>(Math.max(0, items.size()));
        for (JsonNode n : items) {
            out.add(toRow(n));
        }
        return out;
    }

    private static ContractRow toRow(JsonNode n) {
        return new ContractRow(
                String.valueOf(n.path("id").asLong()),
                n.path("number").asText(),
                n.path("title").asText(),
                LocalDate.parse(n.path("endDate").asText()),
                ContractStatus.valueOf(n.path("status").asText()),
                n.path("createdByUsername").asText("")
        );
    }

    @FunctionalInterface
    private interface IoSupplier<T> {
        T get() throws Exception;
    }

    @FunctionalInterface
    private interface UiConsumer<T> {
        void accept(T t);
    }

    private record ContractUpsertModel(Long id, String number, String title, LocalDate endDate, ContractStatus status) {
    }

    private record UserCreateModel(String username, String password, String passwordConfirm, Role role) {
    }

    private record UserDeleteResolution(boolean deleteContracts, Long transferToUserId) {
    }

    public static class ContractRow {
        public final SimpleStringProperty id;
        public final SimpleStringProperty number;
        public final SimpleStringProperty title;
        public final SimpleObjectProperty<LocalDate> endDate;
        public final SimpleObjectProperty<ContractStatus> status;
        public final SimpleStringProperty ownerUsername;

        public ContractRow(String id, String number, String title, LocalDate endDate, ContractStatus status, String ownerUsername) {
            this.id = new SimpleStringProperty(id);
            this.number = new SimpleStringProperty(number);
            this.title = new SimpleStringProperty(title);
            this.endDate = new SimpleObjectProperty<>(endDate);
            this.status = new SimpleObjectProperty<>(status);
            this.ownerUsername = new SimpleStringProperty(ownerUsername);
        }
    }

    public static class UserRow {
        public final SimpleStringProperty id;
        public final SimpleStringProperty username;
        public final SimpleStringProperty role;
        public final SimpleStringProperty activeLabel;
        public final boolean active;

        public UserRow(String id, String username, String role, boolean active) {
            this.id = new SimpleStringProperty(id);
            this.username = new SimpleStringProperty(username);
            this.role = new SimpleStringProperty(role);
            this.active = active;
            this.activeLabel = new SimpleStringProperty(active ? "Да" : "Нет");
        }

        @Override
        public String toString() {
            return username.get() + " (" + role.get() + ")";
        }
    }
}

