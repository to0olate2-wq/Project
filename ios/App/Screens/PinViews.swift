import PlayerCore
import SwiftUI

/// A locked group waiting for its PIN.
struct PinAsk: Identifiable {
    let group: String
    var id: String { group }
}

/// Asks for the PIN; [done] runs once it's right. After five wrong PINs in a row each try waits
/// 30 seconds (as on Android), and Face ID can stand in for the PIN when it's switched on.
struct PinEntry: View {
    let title: String
    let message: String
    let done: () -> Void
    @Environment(Prefs.self) private var prefs
    @Environment(\.dismiss) private var dismiss
    @State private var typed = ""
    @State private var wrong = false
    @State private var waitLeft = PinGuard.app.secondsLeft()
    @State private var askedFace = false
    @FocusState private var focused: Bool

    private var face: String? { prefs.settings.unlockWithFaceID ? Biometrics.name : nil }

    var body: some View {
        NavigationStack {
            VStack(spacing: 18) {
                Image(systemName: "lock.fill").font(.largeTitle).foregroundStyle(Theme.accent)
                Text(message).foregroundStyle(.secondary).multilineTextAlignment(.center)
                SecureField("PIN", text: $typed)
                    .keyboardType(.numberPad)
                    .textContentType(.oneTimeCode)
                    .multilineTextAlignment(.center)
                    .font(.title2.monospacedDigit())
                    .padding(12)
                    .background(.quaternary, in: RoundedRectangle(cornerRadius: 10))
                    .frame(maxWidth: 220)
                    .focused($focused)
                    .disabled(waitLeft > 0)
                    .onChange(of: typed) { _, t in
                        wrong = false
                        guard waitLeft == 0 else { typed = ""; return }
                        if t == prefs.settings.pin {
                            PinGuard.app.noted(right: true)
                            finish()
                        } else if t.count >= max(prefs.settings.pin.count, 4) {
                            PinGuard.app.noted(right: false)
                            waitLeft = PinGuard.app.secondsLeft()
                            wrong = true
                            typed = ""
                        }
                    }
                if waitLeft > 0 {
                    Text("Too many wrong PINs. Try again in \(waitLeft) s.").foregroundStyle(.red).font(.subheadline)
                        .monospacedDigit()
                } else if wrong {
                    Text("That's not the PIN.").foregroundStyle(.red).font(.subheadline)
                }
                if let face {
                    Button {
                        Task { await useFace() }
                    } label: {
                        Label("Use \(face)", systemImage: face == "Touch ID" ? "touchid" : "faceid")
                    }
                    .buttonStyle(.bordered)
                }
                Spacer()
            }
            .padding(24)
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
            .onAppear { focused = true }
            .task {
                if face != nil && !askedFace {
                    askedFace = true
                    await useFace()
                }
            }
            .task(id: waitLeft > 0) {
                while waitLeft > 0 {
                    try? await Task.sleep(nanoseconds: 1_000_000_000)
                    if Task.isCancelled { return }
                    waitLeft = PinGuard.app.secondsLeft()
                }
            }
        }
        .presentationDetents([.medium])
    }

    private func useFace() async {
        if await Biometrics.check(message) {
            PinGuard.app.noted(right: true)
            finish()
        }
    }

    private func finish() {
        dismiss()
        done()
    }
}

/// Sets a new PIN (typed twice), or changes it after the old one.
struct PinSetup: View {
    /// Runs once a new PIN is saved.
    var saved: () -> Void = {}
    @Environment(Prefs.self) private var prefs
    @Environment(\.dismiss) private var dismiss
    @State private var first = ""
    @State private var second = ""
    @State private var old = ""
    @FocusState private var field: Int?

    private var needsOld: Bool { !prefs.settings.pin.isEmpty }
    private var oldOk: Bool { !needsOld || old == prefs.settings.pin }
    private var valid: Bool { first.count >= 4 && first.allSatisfy(\.isNumber) }

    var body: some View {
        NavigationStack {
            Form {
                if needsOld {
                    Section {
                        SecureField("The PIN you have now", text: $old)
                            .keyboardType(.numberPad).focused($field, equals: 0)
                    } footer: {
                        if !old.isEmpty && old.count >= prefs.settings.pin.count && !oldOk {
                            Text("That's not the PIN.").foregroundStyle(.red)
                        }
                    }
                }
                Section {
                    SecureField("New PIN (4 to 8 numbers)", text: $first)
                        .keyboardType(.numberPad).focused($field, equals: 1)
                    SecureField("The new PIN again", text: $second)
                        .keyboardType(.numberPad).focused($field, equals: 2)
                } footer: {
                    if !second.isEmpty && second.count >= first.count && second != first {
                        Text("The two don't match.").foregroundStyle(.red)
                    } else {
                        Text("Locked groups, adult groups and, in kids mode, Settings and the grown-ups' profiles open only with this PIN.")
                    }
                }
                if needsOld {
                    Section {
                        Button("Remove the PIN", role: .destructive) {
                            prefs.settings.pin = ""
                            // No PIN, no lock: kids mode can't stay on without one.
                            if prefs.settings.kidsMode { prefs.setKidsMode(false) }
                            dismiss()
                        }
                        .disabled(!oldOk)
                    } footer: {
                        Text(prefs.settings.kidsMode ? "Without a PIN, no group is locked and kids mode goes off." : "Without a PIN, no group is locked.")
                    }
                }
            }
            .navigationTitle(needsOld ? "Change PIN" : "Set a PIN")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        prefs.settings.pin = String(first.prefix(8))
                        prefs.unlocked = false
                        dismiss()
                        saved()
                    }
                    .disabled(!oldOk || !valid || first != second)
                }
            }
            .onAppear { field = needsOld ? 0 : 1 }
        }
    }
}
