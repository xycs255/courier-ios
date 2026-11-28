import SwiftUI
import SharedUi

/// iOS 入口：整个界面是共享模块里的 Compose 页面（和安卓同一套）
@main
struct iOSApp: App {
  var body: some Scene {
    WindowGroup {
      ComposeView().ignoresSafeArea()
    }
  }
}

struct ComposeView: UIViewControllerRepresentable {
  func makeUIViewController(context: Context) -> UIViewController {
    MainViewControllerKt.MainViewController(amap: AmapBridgeImpl.shared)
  }

  func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
