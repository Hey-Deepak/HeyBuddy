import AVFoundation
import PhoneApp
import UIKit

/// The camera QR scanner Kotlin calls through `IosQrScanner`. Every callback runs on the main thread.
final class CameraQrScanner: NSObject, IosQrScanner {

    func scan(onScanned: @escaping (String) -> Void, onCancelled: @escaping () -> Void, onFailed: @escaping (String) -> Void) {
        guard AVCaptureDevice.default(for: .video) != nil else {
            onFailed("This phone has no camera. Type the code instead.")
            return
        }
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized:
            present(onScanned: onScanned, onCancelled: onCancelled, onFailed: onFailed)
        case .notDetermined:
            AVCaptureDevice.requestAccess(for: .video) { granted in
                DispatchQueue.main.async {
                    if granted {
                        self.present(onScanned: onScanned, onCancelled: onCancelled, onFailed: onFailed)
                    } else {
                        onFailed("Camera access is off. Type the code instead.")
                    }
                }
            }
        default:
            onFailed("Camera access is off for Hey Buddy. Turn it on in Settings, or type the code.")
        }
    }

    private func present(onScanned: @escaping (String) -> Void, onCancelled: @escaping () -> Void, onFailed: @escaping (String) -> Void) {
        guard let top = Self.topViewController() else {
            onFailed("The scanner couldn't open. Type the code instead.")
            return
        }
        let scanner = ScannerViewController(onScanned: onScanned, onCancelled: onCancelled, onFailed: onFailed)
        scanner.modalPresentationStyle = .fullScreen
        top.present(scanner, animated: true)
    }

    private static func topViewController() -> UIViewController? {
        let window = UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .flatMap { $0.windows }
            .first { $0.isKeyWindow }
        var top = window?.rootViewController
        while let presented = top?.presentedViewController {
            top = presented
        }
        return top
    }
}

/// Live camera with teal corner brackets; reads the first QR in view, no shutter.
private final class ScannerViewController: UIViewController, AVCaptureMetadataOutputObjectsDelegate {

    private let onScanned: (String) -> Void
    private let onCancelled: () -> Void
    private let onFailed: (String) -> Void
    private let session = AVCaptureSession()
    private let sessionQueue = DispatchQueue(label: "com.heybuddy.scanner")
    private var finished = false

    private static let background = UIColor(red: 0x08 / 255.0, green: 0x0A / 255.0, blue: 0x10 / 255.0, alpha: 1)
    private static let teal = UIColor(red: 0x00 / 255.0, green: 0xD4 / 255.0, blue: 0xB4 / 255.0, alpha: 1)
    private static let textMid = UIColor(red: 0x9C / 255.0, green: 0xA3 / 255.0, blue: 0xAF / 255.0, alpha: 1)
    private static let frameSide: CGFloat = 240
    private static let bracketLength: CGFloat = 32
    private static let bracketWidth: CGFloat = 4

    init(onScanned: @escaping (String) -> Void, onCancelled: @escaping () -> Void, onFailed: @escaping (String) -> Void) {
        self.onScanned = onScanned
        self.onCancelled = onCancelled
        self.onFailed = onFailed
        super.init(nibName: nil, bundle: nil)
    }

    required init?(coder: NSCoder) {
        fatalError("Not used from a storyboard")
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = Self.background

        guard let camera = AVCaptureDevice.default(for: .video),
              let input = try? AVCaptureDeviceInput(device: camera),
              session.canAddInput(input) else {
            finish { self.onFailed("The camera couldn't start. Type the code instead.") }
            return
        }
        session.addInput(input)

        let output = AVCaptureMetadataOutput()
        guard session.canAddOutput(output) else {
            finish { self.onFailed("The camera couldn't read codes. Type the code instead.") }
            return
        }
        session.addOutput(output)
        output.setMetadataObjectsDelegate(self, queue: .main)
        output.metadataObjectTypes = [.qr]

        let preview = AVCaptureVideoPreviewLayer(session: session)
        preview.videoGravity = .resizeAspectFill
        preview.frame = view.bounds
        view.layer.addSublayer(preview)

        addBrackets()
        addHintAndCancel()
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        sessionQueue.async { self.session.startRunning() }
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        sessionQueue.async { self.session.stopRunning() }
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        view.layer.sublayers?.compactMap { $0 as? AVCaptureVideoPreviewLayer }.forEach { $0.frame = view.bounds }
    }

    func metadataOutput(_ output: AVCaptureMetadataOutput, didOutput metadataObjects: [AVMetadataObject], from connection: AVCaptureConnection) {
        guard let code = metadataObjects.compactMap({ $0 as? AVMetadataMachineReadableCodeObject }).first?.stringValue else { return }
        UINotificationFeedbackGenerator().notificationOccurred(.success)
        finish { self.onScanned(code) }
    }

    @objc private func cancel() {
        finish { self.onCancelled() }
    }

    // Reports once, after the scanner is gone, so the next screen isn't covered.
    private func finish(_ report: @escaping () -> Void) {
        guard !finished else { return }
        finished = true
        if presentingViewController != nil {
            dismiss(animated: true, completion: report)
        } else {
            DispatchQueue.main.async(execute: report)
        }
    }

    private func addBrackets() {
        let frame = UIView()
        frame.translatesAutoresizingMaskIntoConstraints = false
        frame.isUserInteractionEnabled = false
        view.addSubview(frame)
        NSLayoutConstraint.activate([
            frame.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            frame.centerYAnchor.constraint(equalTo: view.centerYAnchor),
            frame.widthAnchor.constraint(equalToConstant: Self.frameSide),
            frame.heightAnchor.constraint(equalToConstant: Self.frameSide)
        ])

        let side = Self.frameSide
        let length = Self.bracketLength
        let path = UIBezierPath()
        for (corner, horizontal, vertical) in [
            (CGPoint(x: 0, y: 0), CGFloat(1), CGFloat(1)),
            (CGPoint(x: side, y: 0), CGFloat(-1), CGFloat(1)),
            (CGPoint(x: 0, y: side), CGFloat(1), CGFloat(-1)),
            (CGPoint(x: side, y: side), CGFloat(-1), CGFloat(-1))
        ] {
            path.move(to: CGPoint(x: corner.x + horizontal * length, y: corner.y))
            path.addLine(to: corner)
            path.addLine(to: CGPoint(x: corner.x, y: corner.y + vertical * length))
        }
        let brackets = CAShapeLayer()
        brackets.path = path.cgPath
        brackets.strokeColor = Self.teal.cgColor
        brackets.fillColor = UIColor.clear.cgColor
        brackets.lineWidth = Self.bracketWidth
        brackets.lineCap = .round
        frame.layer.addSublayer(brackets)
    }

    private func addHintAndCancel() {
        let hint = UILabel()
        hint.text = "Point the camera at the code on your Mac"
        hint.textColor = Self.textMid
        hint.font = .preferredFont(forTextStyle: .subheadline)
        hint.textAlignment = .center
        hint.numberOfLines = 0
        hint.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(hint)

        let cancelButton = UIButton(type: .system)
        cancelButton.setTitle("Cancel", for: .normal)
        cancelButton.setTitleColor(Self.teal, for: .normal)
        cancelButton.titleLabel?.font = .monospacedSystemFont(ofSize: 17, weight: .semibold)
        cancelButton.addTarget(self, action: #selector(cancel), for: .touchUpInside)
        cancelButton.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(cancelButton)

        NSLayoutConstraint.activate([
            hint.leadingAnchor.constraint(equalTo: view.leadingAnchor, constant: 24),
            hint.trailingAnchor.constraint(equalTo: view.trailingAnchor, constant: -24),
            hint.centerYAnchor.constraint(equalTo: view.centerYAnchor, constant: Self.frameSide / 2 + 40),
            cancelButton.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            cancelButton.bottomAnchor.constraint(equalTo: view.safeAreaLayoutGuide.bottomAnchor, constant: -24)
        ])
    }
}
