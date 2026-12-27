import Shared
import SwiftUI
import UIKit

/// Swift host for the shared Compose UI. The Kotlin Multiplatform
/// `shared` module produces the `Shared` framework; this view is the
/// entire iOS shell — all screens, state and the Supabase contract live
/// in common Kotlin. Backend config is read from Info.plist keys
/// `SQUID_SUPABASE_URL` / `SQUID_SUPABASE_ANON_KEY` (set via build
/// settings or xcconfig, never committed with a private deployment's key).
struct ContentView: View {
    var body: some View {
        ComposeView()
            .ignoresSafeArea()
            // Open-by-default: verified Universal Links for
            // squidcloud.vercel.app (see SquidCloud.entitlements +
            // /.well-known/apple-app-site-association) and the
            // live.squidcloud.app:// recovery scheme both land here.
            .onOpenURL { url in
                MainViewControllerKt.handleOpenURL(url.absoluteString)
            }
    }
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        let info = Bundle.main.infoDictionary
        let url = info?["SQUID_SUPABASE_URL"] as? String ?? ""
        let anonKey = info?["SQUID_SUPABASE_ANON_KEY"] as? String ?? ""
        return MainViewControllerKt.MainViewController(supabaseUrl: url, anonKey: anonKey)
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
