import SwiftUI
import UIKit

/// The second way in: models its owner picks, paid for through Claude.
struct RouterPage: View {
    let connect: () -> Void
    /// Says what was wrong with the key, or nothing once it is saved.
    let paste: (String) async -> String?
    let close: () -> Void
    @State private var trouble: String?
    @State private var checking = false

    var body: some View {
        FlightPage(title: "Claude", id: "router.done", close: close) {
            VStack(alignment: .leading, spacing: 8) {
                Text("Use your own Claude key").font(.title.weight(.bold)).tracking(-0.8).accessibilityAddTraits(.isHeader)
                Text("클로드 키를 복사한 다음 아래 버튼을 누르세요.")
                    .foregroundStyle(FlightPalette.detail).lineSpacing(3)
            }
            .fixedSize(horizontal: false, vertical: true).padding(.horizontal, 6)
            FlightSection {
                FlightRow(title: "비용", note: "내 Claude API 크레딧에서만 나가요", icon: "creditcard.fill", hue: .mint)
                FlightRow(title: "공유되는 것", note: "화면은 Anthropic으로, 목소리는 Apple 음성 인식으로", icon: "eye.fill", hue: .lilac)
            }
        } bottom: {
            VStack(spacing: 6) {
                if let trouble {
                    Text(trouble).font(.subheadline.weight(.medium)).multilineTextAlignment(.center).padding(.bottom, 4)
                        .accessibilityIdentifier("router.trouble")
                }
                Button(checking ? "확인 중…" : "복사한 키 붙여넣기", action: add).buttonStyle(FlightButton()).disabled(checking)
                    .accessibilityIdentifier("router.paste")
            }
            .frame(maxWidth: 370).frame(maxWidth: .infinity).padding(.horizontal, 22).padding(.top, 8).padding(.bottom, 6)
        }
    }
    private func add() {
        guard let key = UIPasteboard.general.string?.trimmingCharacters(in: .whitespacesAndNewlines), key.hasPrefix("sk-ant-") else {
            trouble = "먼저 platform.claude.com에서 키를 복사하세요. sk-ant-로 시작해요."
            return
        }
        checking = true
        trouble = nil
        Task {
            _ = await RouterEars.ask()
            trouble = await paste(key)
            if trouble == nil { UIPasteboard.general.items = [] }
            checking = false
        }
    }
}
