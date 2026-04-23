package application.controller;

import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

import application.model.ClienteModel;
import application.model.ProdutoModel;
import application.model.UsuarioModel;
import application.model.VendaModel;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.scene.control.TextArea;
import javafx.geometry.Insets;

public class VendaController implements Initializable {

    @FXML private TextField txtProduto, txtQtd;
    @FXML private TableView<ProdutoModel> tabItens;
    @FXML private TableColumn<ProdutoModel, String> colNome;
    @FXML private TableColumn<ProdutoModel, Integer> colQtd;
    @FXML private TableColumn<ProdutoModel, Double> colPreco;
    @FXML private ComboBox<ClienteModel> cbCliente;
    @FXML private Label lblTotal;

    private List<ProdutoModel> itens = new ArrayList<>();
    private double total = 0;
    private UsuarioModel usuarioLogado;
    private int ultimoIdVenda = 0;  // armazena o ID da última venda finalizada

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        colNome.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(d.getValue().getNome()));
        colQtd.setCellValueFactory(d -> new javafx.beans.property.SimpleIntegerProperty(d.getValue().getQuantidade()).asObject());
        colPreco.setCellValueFactory(d -> new javafx.beans.property.SimpleDoubleProperty(d.getValue().getPreco()).asObject());
        carregarClientes();
    }

    private void carregarClientes() {
        List<ClienteModel> lista = ClienteModel.buscar("");
        cbCliente.setItems(FXCollections.observableArrayList(lista));

        cbCliente.setCellFactory(lv -> new ListCell<>() {
            protected void updateItem(ClienteModel c, boolean empty) {
                super.updateItem(c, empty);
                setText(empty ? "" : c.getNome() + (c.getStatus().equals("Inativo") ? " (Inativo)" : ""));
            }
        });
        cbCliente.setButtonCell(new ListCell<>() {
            protected void updateItem(ClienteModel c, boolean empty) {
                super.updateItem(c, empty);
                setText(empty ? "" : c.getNome());
            }
        });
        cbCliente.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null && "Inativo".equals(newVal.getStatus())) {
                alerta("Cliente inativo não pode realizar compras!");
                cbCliente.getSelectionModel().clearSelection();
            }
        });
    }

    @FXML
    public void adicionarItem() {
        if(txtProduto.getText().isEmpty() || txtQtd.getText().isEmpty()) {
            alerta("Informe produto e quantidade!");
            return;
        }
        ProdutoModel p = new ProdutoModel();
        p.Buscar(txtProduto.getText());
        if(p.getID() == 0) {
            alerta("Produto não encontrado!");
            return;
        }
        int qtd;
        try {
            qtd = Integer.parseInt(txtQtd.getText());
        } catch(Exception e) {
            alerta("Quantidade inválida!");
            return;
        }
        if(p.getQuantidade() <= 0) {
            alerta("Produto sem estoque!");
            return;
        }
        if(qtd > p.getQuantidade()) {
            alerta("Quantidade maior que o estoque disponível!");
            return;
        }
        ProdutoModel item = new ProdutoModel(
            p.getID(),
            p.getNome(),
            p.getCodBarras(),
            p.getDescricao(),
            p.getCategoria(),
            p.getPreco(),
            qtd
        );
        itens.add(item);
        total += p.getPreco() * qtd;
        atualizarTabela();
        lblTotal.setText("Total: R$ " + total);
        txtProduto.clear();
        txtQtd.clear();
    }

    private void atualizarTabela() {
        tabItens.setItems(FXCollections.observableArrayList(itens));
    }

    @FXML
    public void finalizarVenda() {
        ClienteModel cliente = cbCliente.getValue();
        if (cliente == null) {
            alerta("Selecione um cliente!");
            return;
        }
        if (itens.isEmpty()) {
            alerta("Adicione itens à venda!");
            return;
        }
        if ("Inativo".equals(cliente.getStatus())) {
            alerta("Cliente inativo não pode realizar compras!");
            return;
        }

        try {
            java.net.URL url = getClass().getResource("/application/view/PagamentoView.fxml");
            if (url == null) {
                alerta("Arquivo PagamentoView.fxml não encontrado!");
                return;
            }
            FXMLLoader loader = new FXMLLoader(url);
            loader.setResources(null);
            Parent root = loader.load();
            PagamentoController pagController = loader.getController();
            pagController.setTotal(total);
            pagController.setUsuarioLogado(usuarioLogado);

            Stage pagStage = new Stage();
            pagStage.setTitle("Pagamento");
            pagStage.setScene(new Scene(root));
            pagStage.initModality(javafx.stage.Modality.APPLICATION_MODAL);
            pagStage.showAndWait();

            if (pagController.isAprovado()) {
                double descontoPercent = pagController.getDescontoPercent();
                double totalComDesconto = pagController.getTotalComDesconto();
                List<PagamentoController.PagamentoEntry> pagamentos = pagController.getPagamentos();
                double valorRecebidoDinheiro = pagController.getValorRecebidoDinheiro();
                double troco = pagController.getTroco();

                VendaModel venda = new VendaModel(cliente.getId(), totalComDesconto);
                int idVenda = venda.salvarVendaComPagamentos(itens, descontoPercent, totalComDesconto,
                                        pagamentos, valorRecebidoDinheiro, troco, usuarioLogado.getId());
                if (idVenda == 0) {
                    alerta("Erro ao finalizar venda! Verifique o estoque.");
                    return;
                }
                ultimoIdVenda = idVenda;  // guarda o ID da venda
                alerta("Venda finalizada com sucesso! ID: " + idVenda);
                gerarComprovante(cliente, itens, total, descontoPercent, totalComDesconto,
                                 pagamentos, valorRecebidoDinheiro, troco);

                itens.clear();
                total = 0;
                atualizarTabela();
                lblTotal.setText("Total: R$ 0.00");
                cbCliente.getSelectionModel().clearSelection();
            }
        } catch (Exception e) {
            e.printStackTrace();
            alerta("Erro ao abrir tela de pagamento: " + e.getMessage());
        }
    }

    @FXML
    public void cancelarVenda() {
        if (usuarioLogado == null || 
            (!usuarioLogado.getTipo().equalsIgnoreCase("admin") && 
             !usuarioLogado.getTipo().equalsIgnoreCase("gerente"))) {
            alerta("Apenas administradores ou gerentes podem cancelar vendas!");
            return;
        }
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle("Cancelar Venda");
        dialog.setHeaderText("Digite o ID da venda:");
        dialog.setContentText("ID:");
        dialog.showAndWait().ifPresent(idStr -> {
            try {
                int idVenda = Integer.parseInt(idStr);
                TextInputDialog motivoDialog = new TextInputDialog();
                motivoDialog.setTitle("Motivo");
                motivoDialog.setHeaderText("Informe o motivo do cancelamento:");
                motivoDialog.showAndWait().ifPresent(motivo -> {
                    VendaModel v = new VendaModel(0, 0);
                    boolean cancelado = v.cancelarVenda(idVenda, motivo, usuarioLogado.getId());
                    if (cancelado) {
                        // se o ID cancelado for exatamente o da última venda, limpa o campo
                        if (idVenda == ultimoIdVenda) {
                            ultimoIdVenda = 0;
                        }
                        // limpa o carrinho (caso o usuário ainda tenha itens)
                        itens.clear();
                        total = 0;
                        atualizarTabela();
                        lblTotal.setText("Total: R$ 0.00");
                        cbCliente.getSelectionModel().clearSelection();
                    }
                });
            } catch (Exception e) {
                alerta("ID inválido!");
            }
        });
    }

    @FXML
    public void cancelarUltimaVenda() {
        if (ultimoIdVenda == 0) {
            alerta("Nenhuma venda foi realizada nesta sessão ou a última venda já foi cancelada.");
            return;
        }
        if (usuarioLogado == null || 
            (!usuarioLogado.getTipo().equalsIgnoreCase("admin") && 
             !usuarioLogado.getTipo().equalsIgnoreCase("gerente"))) {
            alerta("Apenas administradores ou gerentes podem cancelar vendas!");
            return;
        }
        TextInputDialog motivoDialog = new TextInputDialog();
        motivoDialog.setTitle("Motivo");
        motivoDialog.setHeaderText("Informe o motivo do cancelamento da venda ID " + ultimoIdVenda + ":");
        motivoDialog.showAndWait().ifPresent(motivo -> {
            VendaModel v = new VendaModel(0, 0);
            boolean cancelado = v.cancelarVenda(ultimoIdVenda, motivo, usuarioLogado.getId());
            if (cancelado) {
                alerta("Venda " + ultimoIdVenda + " cancelada com sucesso!");
                ultimoIdVenda = 0;
                // limpa o carrinho atual (por precaução)
                itens.clear();
                total = 0;
                atualizarTabela();
                lblTotal.setText("Total: R$ 0.00");
                cbCliente.getSelectionModel().clearSelection();
            }
        });
    }

    private void gerarComprovante(ClienteModel cliente, List<ProdutoModel> itensVendidos, 
            double totalOriginal, double descontoPercent, double totalComDesconto,
            List<PagamentoController.PagamentoEntry> pagamentos, 
            double valorRecebidoDinheiro, double troco) {
        StringBuilder sb = new StringBuilder();
        sb.append("========== CUPOM NÃO FISCAL ==========\n");
        sb.append("EletroTech Distribuidora\n");
        sb.append("Data: ").append(java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss"))).append("\n");
        sb.append("---------------------------------------\n");
        sb.append("Cliente: ").append(cliente.getNome()).append("\n");
        sb.append("CPF/CNPJ: ").append(cliente.getCpf()).append("\n");
        sb.append("---------------------------------------\n");
        sb.append("ITENS VENDIDOS:\n");
        for (ProdutoModel p : itensVendidos) {
            sb.append(String.format("%s (x%d) - R$ %.2f\n", p.getNome(), p.getQuantidade(), p.getPreco() * p.getQuantidade()));
        }
        sb.append("---------------------------------------\n");
        sb.append(String.format("Subtotal: R$ %.2f\n", totalOriginal));
        if (descontoPercent > 0) {
            sb.append(String.format("Desconto (%.1f%%): R$ %.2f\n", descontoPercent, totalOriginal - totalComDesconto));
        }
        sb.append(String.format("Total a pagar: R$ %.2f\n", totalComDesconto));
        sb.append("---------------------------------------\n");
        sb.append("PAGAMENTOS:\n");
        double totalPago = 0;
        for (PagamentoController.PagamentoEntry pag : pagamentos) {
            sb.append(String.format("%s: R$ %.2f\n", pag.getForma(), pag.getValor()));
            totalPago += pag.getValor();
        }
        if (valorRecebidoDinheiro > 0) {
            sb.append(String.format("Dinheiro recebido: R$ %.2f\n", valorRecebidoDinheiro));
            totalPago += valorRecebidoDinheiro;
        }
        sb.append(String.format("Troco: R$ %.2f\n", troco));
        sb.append("=======================================\n");
        sb.append("Obrigado pela compra!\n");
        sb.append("Volte sempre!\n");

        Stage stage = new Stage();
        stage.setTitle("Comprovante de Venda");
        stage.initModality(javafx.stage.Modality.APPLICATION_MODAL);
        TextArea textArea = new TextArea(sb.toString());
        textArea.setEditable(false);
        textArea.setFont(javafx.scene.text.Font.font("Monospaced", 12));
        Button btnFechar = new Button("Fechar");
        btnFechar.setOnAction(e -> stage.close());
        VBox vbox = new VBox(10, textArea, btnFechar);
        vbox.setPadding(new Insets(10));
        textArea.setPrefHeight(400);
        Scene scene = new Scene(vbox, 500, 500);
        stage.setScene(scene);
        stage.show();
    }

    private void alerta(String msg) {
        Alert a = new Alert(Alert.AlertType.INFORMATION);
        a.setContentText(msg);
        a.showAndWait();
    }

    public void setUsuarioLogado(UsuarioModel usuario) {
        this.usuarioLogado = usuario;
    }
}