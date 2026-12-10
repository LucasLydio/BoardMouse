using System.Diagnostics;
using System.Drawing;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Runtime.InteropServices;
using System.Text.Json;
using System.Windows.Forms;

namespace BoardMouse.Desktop;

internal static class Program
{
    [STAThread]
    private static void Main()
    {
        ApplicationConfiguration.Initialize();
        Application.Run(new MainForm());
    }
}

internal sealed class MainForm : Form
{
    private const int DefaultPort = 8765;
    private readonly Label status = new() { AutoSize = true, Text = "Starting receiver..." };
    private readonly Label address = new() { AutoSize = true };
    private readonly NumericUpDown port = new() { Minimum = 1, Maximum = 65535, Value = DefaultPort, Width = 100 };
    private readonly Button restart = new() { Text = "Restart receiver", AutoSize = true };
    private readonly NotifyIcon tray = new();
    private TcpListener? listener;
    private CancellationTokenSource? cancellation;
    private int connectedClients;

    public MainForm()
    {
        Text = "BoardMouse Desktop";
        MinimumSize = new Size(430, 270);
        Size = new Size(520, 330);
        StartPosition = FormStartPosition.CenterScreen;
        BackColor = Color.FromArgb(20, 24, 31);
        ForeColor = Color.FromArgb(235, 240, 247);
        Font = new Font("Segoe UI", 10);

        var heading = new Label { Text = "BoardMouse Desktop", AutoSize = true, Font = new Font("Segoe UI", 19, FontStyle.Bold), ForeColor = Color.White, Location = new Point(22, 20) };
        var subtitle = new Label { Text = "Your Windows notebook is ready to act as a wireless touchpad receiver.", AutoSize = true, ForeColor = Color.LightGray, Location = new Point(24, 62) };
        var ipTitle = new Label { Text = "NOTEBOOK ADDRESS", AutoSize = true, ForeColor = Color.Silver, Location = new Point(24, 112) };
        address.Location = new Point(24, 137);
        address.Font = new Font("Consolas", 17, FontStyle.Bold);
        address.ForeColor = Color.FromArgb(90, 210, 150);
        var portTitle = new Label { Text = "PORT", AutoSize = true, ForeColor = Color.Silver, Location = new Point(24, 188) };
        port.Location = new Point(24, 212);
        restart.Location = new Point(145, 210);
        restart.Click += async (_, _) => await StartReceiverAsync();
        status.Location = new Point(24, 258);
        status.ForeColor = Color.LightSkyBlue;
        Controls.AddRange([heading, subtitle, ipTitle, address, portTitle, port, restart, status]);

        tray.Text = "BoardMouse Desktop";
        tray.Icon = SystemIcons.Application;
        tray.Visible = true;
        tray.DoubleClick += (_, _) => RestoreWindow();
        var menu = new ContextMenuStrip();
        menu.Items.Add("Open BoardMouse", null, (_, _) => RestoreWindow());
        menu.Items.Add("Exit", null, (_, _) => Close());
        tray.ContextMenuStrip = menu;

        Resize += (_, _) => { if (WindowState == FormWindowState.Minimized) HideToTray(); };
        FormClosing += (_, _) => { cancellation?.Cancel(); listener?.Stop(); tray.Visible = false; tray.Dispose(); };
        Shown += async (_, _) => await StartReceiverAsync();
    }

    private async Task StartReceiverAsync()
    {
        cancellation?.Cancel();
        listener?.Stop();
        cancellation = new CancellationTokenSource();
        try
        {
            var selectedPort = (int)port.Value;
            var next = new TcpListener(IPAddress.Any, selectedPort);
            next.Start();
            listener = next;
            address.Text = string.Join("   ", GetLocalIPv4());
            status.Text = $"● Listening on all network adapters · TCP {selectedPort}";
            status.ForeColor = Color.FromArgb(90, 210, 150);
            restart.Enabled = false;
            _ = AcceptClientsAsync(next, cancellation.Token);
        }
        catch (Exception ex)
        {
            status.Text = "● Could not start: " + ex.Message;
            status.ForeColor = Color.Salmon;
        }
        finally { restart.Enabled = true; }
        await Task.CompletedTask;
    }

    private async Task AcceptClientsAsync(TcpListener server, CancellationToken token)
    {
        while (!token.IsCancellationRequested)
        {
            try
            {
                var client = await server.AcceptTcpClientAsync(token);
                Interlocked.Increment(ref connectedClients);
                UpdateStatus($"● Connected · {connectedClients} phone(s) · TCP {(int)port.Value}", Color.LightGreen);
                _ = HandleClientAsync(client, token);
            }
            catch (OperationCanceledException) { break; }
            catch (ObjectDisposedException) { break; }
            catch (SocketException) when (token.IsCancellationRequested) { break; }
            catch (Exception ex) { UpdateStatus("● Receiver error: " + ex.Message, Color.Salmon); }
        }
    }

    private async Task HandleClientAsync(TcpClient client, CancellationToken token)
    {
        using (client)
        using (var reader = new StreamReader(client.GetStream()))
        {
            try
            {
                while (!token.IsCancellationRequested)
                {
                    var line = await reader.ReadLineAsync(token);
                    if (line is null) break;
                    try { ProcessCommand(line); }
                    catch (JsonException) { /* Ignore malformed input. */ }
                }
            }
            catch (IOException) { }
            catch (OperationCanceledException) { }
        }
        var remaining = Math.Max(0, Interlocked.Decrement(ref connectedClients));
        UpdateStatus(remaining == 0
            ? $"● Listening · No phone connected · TCP {(int)port.Value}"
            : $"● Connected · {remaining} phone(s) · TCP {(int)port.Value}",
            remaining == 0 ? Color.LightSkyBlue : Color.LightGreen);
    }

    private static void ProcessCommand(string line)
    {
        using var document = JsonDocument.Parse(line);
        var root = document.RootElement;
        if (!root.TryGetProperty("type", out var typeElement)) return;
        var type = typeElement.GetString();
        switch (type)
        {
            case "move":
                var dx = GetInt(root, "dx");
                var dy = GetInt(root, "dy");
                Mouse.Move(dx, dy);
                break;
            case "click":
                var button = root.TryGetProperty("button", out var b) ? b.GetString() : "left";
                Mouse.Click(button);
                break;
            case "buttonDown":
                var downButton = root.TryGetProperty("button", out var down) ? down.GetString() : "left";
                Mouse.ButtonDown(downButton);
                break;
            case "buttonUp":
                var upButton = root.TryGetProperty("button", out var up) ? up.GetString() : "left";
                Mouse.ButtonUp(upButton);
                break;
            case "scroll":
                Mouse.Scroll(GetInt(root, "dy"));
                break;
        }
    }

    private static int GetInt(JsonElement root, string name) =>
        root.TryGetProperty(name, out var value) && value.TryGetInt32(out var number) ? number : 0;

    private void UpdateStatus(string message, Color color)
    {
        if (IsDisposed || !IsHandleCreated) return;
        BeginInvoke(new Action(() => { status.Text = message; status.ForeColor = color; }));
    }

    private static string[] GetLocalIPv4() =>
        NetworkInterface.GetAllNetworkInterfaces()
            .Where(n => n.OperationalStatus == OperationalStatus.Up && n.NetworkInterfaceType != NetworkInterfaceType.Loopback)
            .SelectMany(n => n.GetIPProperties().UnicastAddresses)
            .Where(a => a.Address.AddressFamily == AddressFamily.InterNetwork && !IPAddress.IsLoopback(a.Address))
            .Select(a => a.Address.ToString())
            .Distinct().ToArray();

    private void HideToTray()
    {
        Hide();
        tray.ShowBalloonTip(1200, "BoardMouse is running", "Open the tray icon to view connection details.", ToolTipIcon.Info);
    }

    private void RestoreWindow()
    {
        Show();
        WindowState = FormWindowState.Normal;
        Activate();
    }
}

internal static class Mouse
{
    private const uint MoveFlag = 0x0001, LeftDown = 0x0002, LeftUp = 0x0004,
        RightDown = 0x0008, RightUp = 0x0010, MiddleDown = 0x0020,
        MiddleUp = 0x0040, Wheel = 0x0800;

    [StructLayout(LayoutKind.Sequential)]
    private struct INPUT { public uint type; public InputUnion data; }
    [StructLayout(LayoutKind.Explicit)]
    private struct InputUnion { [FieldOffset(0)] public MOUSEINPUT mouse; }
    [StructLayout(LayoutKind.Sequential)]
    private struct MOUSEINPUT
    {
        public int dx, dy;
        public uint mouseData, dwFlags, time;
        public nint dwExtraInfo;
    }

    [DllImport("user32.dll", SetLastError = true)]
    private static extern uint SendInput(uint count, INPUT[] inputs, int size);

    public static void Move(int dx, int dy) => Send(MoveFlag, dx, dy);
    public static void Scroll(int amount) => Send(Wheel, 0, 0, unchecked((uint)(amount * 120)));

    public static void Click(string? button)
    {
        ButtonDown(button);
        ButtonUp(button);
    }

    public static void ButtonDown(string? button) => Send(button switch
    {
        "right" => RightDown,
        "middle" => MiddleDown,
        _ => LeftDown
    });

    public static void ButtonUp(string? button) => Send(button switch
    {
        "right" => RightUp,
        "middle" => MiddleUp,
        _ => LeftUp
    });

    private static void Send(uint flags, int dx = 0, int dy = 0, uint data = 0)
    {
        var input = new INPUT
        {
            type = 0,
            data = new InputUnion { mouse = new MOUSEINPUT { dx = dx, dy = dy, mouseData = data, dwFlags = flags } }
        };
        SendInput(1, [input], Marshal.SizeOf<INPUT>());
    }
}
